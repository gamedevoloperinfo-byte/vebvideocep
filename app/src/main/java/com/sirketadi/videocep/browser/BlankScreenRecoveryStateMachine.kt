package com.sirketadi.videocep.browser

import android.os.Handler
import android.os.Looper
import android.webkit.WebView

/**
 * States for the blank-screen recovery state machine.
 */
enum class BlankRecoveryState {
    /** Normal browsing — no recovery in progress. */
    MONITORING,
    /** Detected a possible blank screen, verifying. */
    CHECKING,
    /** Performing a same-WebView reload. */
    SOFT_RELOAD,
    /** Switching to an alternate compatibility profile. */
    PROFILE_SWITCH,
    /** Destroying and recreating the WebView. */
    HARD_RECREATION,
    /** Recovery succeeded — page is rendering again. */
    RECOVERED,
    /** All recovery attempts exhausted for this URL. */
    GAVE_UP
}

/**
 * Snapshot of the WebView state captured before a destructive recovery step
 * so state can be restored after WebView recreation.
 */
data class BlankRecoverySnapshot(
    val url: String,
    val scrollX: Int,
    val scrollY: Int,
    val historyUrls: List<String>,
    val profileType: ProfileType,
    val desktopMode: Boolean,
    val stateBundle: android.os.Bundle?,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Drives blank-screen recovery for a single [BrowserSession].
 *
 * Recovery sequence per URL (each step is tried at most once):
 *  1. **Wait / verify** – confirm the screen is truly blank with two
 *     independent visual probes separated by [VERIFICATION_DELAY_MS].
 *  2. **Visual refresh** – JS scroll nudge to force a repaint.
 *  3. **Soft reload** – [WebView.reload] without clearing caches.
 *  4. **Cache-bypass reload** – `loadUrl` with `Cache-Control: no-cache`.
 *  5. **Profile switch** – switch to a different [BrowserCompatibilityProfile].
 *  6. **Hard recreation** – destroy and recreate the WebView.
 *
 * Limits per URL:  1 soft reload, 1 profile change, 1 hard recreation.
 * The machine will never enter an infinite-reload loop.
 */
class BlankScreenRecoveryStateMachine(
    private val session: BrowserSession,
    private val onProfileSwitch: (BrowserSession, ProfileType) -> Unit,
    private val onHardRecreation: (BrowserSession, BlankRecoverySnapshot) -> Unit,
) {
    @Volatile
    var state: BlankRecoveryState = BlankRecoveryState.MONITORING
        private set

    /** Last snapshot taken before a destructive step. */
    var lastSnapshot: BlankRecoverySnapshot? = null
        private set

    private val mainHandler: Handler? = try {
        Handler(Looper.getMainLooper())
    } catch (e: RuntimeException) {
        null // For pure unit tests where Looper is not mocked
    }

    // ── Per-URL attempt counters (reset on navigation) ───────────────
    private var currentUrl: String = ""
    private var softReloadCount = 0
    private var profileSwitchCount = 0
    private var hardRecreationCount = 0

    // ── Limits ────────────────────────────────────────────────────────
    companion object {
        private const val MAX_SOFT_RELOADS = 1
        private const val MAX_PROFILE_SWITCHES = 1
        private const val MAX_HARD_RECREATIONS = 1
        private const val VERIFICATION_DELAY_MS = 1_500L
        private const val VISUAL_REFRESH_JS =
            "window.scrollBy(0,1);setTimeout(function(){window.scrollBy(0,-1);},50);"
        private const val READINESS_CHECK_JS = """
            (function(){
                var r = {};
                r.readyState = document.readyState;
                r.hasBody = !!document.body;
                r.bodyHeight = document.body ? document.body.scrollHeight : 0;
                r.hasText = document.body ? (document.body.innerText || '').trim().length > 0 : false;
                r.hasMedia = document.querySelectorAll('video, iframe, audio, embed, object, canvas').length > 0;
                return JSON.stringify(r);
            })();
        """
    }

    // ── Public API ────────────────────────────────────────────────────

    /**
     * Called when the page URL changes.  Resets per-URL counters.
     */
    fun onNavigationChanged(newUrl: String) {
        if (newUrl != currentUrl) {
            currentUrl = newUrl
            softReloadCount = 0
            profileSwitchCount = 0
            hardRecreationCount = 0
            state = BlankRecoveryState.MONITORING
        }
    }

    /**
     * Entry point: called when a blank screen is suspected (e.g. from a
     * visual probe or a progress-stall detector).
     *
     * Runs the first verification step and, if confirmed, walks through the
     * recovery sequence.
     */
    fun onBlankScreenSuspected(view: WebView) {
        if (state != BlankRecoveryState.MONITORING && state != BlankRecoveryState.RECOVERED) {
            return // recovery already in progress or gave up
        }
        if (session.recoveryState == RendererRecoveryState.CLOSED) return

        state = BlankRecoveryState.CHECKING
        val targetUrl = view.url ?: currentUrl
        session.loadState = BrowserLoadState.Recovering(targetUrl, state)
        DebugLogger.log(
            "BLANK_RECOVERY_CHECK_STARTED",
            "sessionId=${session.sessionId} | url=${targetUrl.substringBefore('?')}"
        )
        verifyAndRecover(view, targetUrl, probeNumber = 1)
    }

    /**
     * Call when recovery is no longer needed (e.g. user navigated away,
     * tab closed, etc.).
     */
    fun cancel() {
        state = BlankRecoveryState.MONITORING
    }

    // ── Recovery pipeline ─────────────────────────────────────────────

    private fun verifyAndRecover(view: WebView, targetUrl: String, probeNumber: Int) {
        if (!isViewValid(view, targetUrl)) {
            state = BlankRecoveryState.MONITORING
            return
        }

        evaluateReadiness(view) { signals ->
            if (signals == null) {
                state = BlankRecoveryState.MONITORING
                return@evaluateReadiness
            }

            val isBlank = isScreenBlank(signals)
            DebugLogger.log(
                "BLANK_RECOVERY_PROBE",
                "sessionId=${session.sessionId} | probe=$probeNumber | blank=$isBlank | signals=$signals"
            )

            if (!isBlank) {
                state = BlankRecoveryState.RECOVERED
                session.loadState = BrowserLoadState.Interactive(
                    url = targetUrl,
                    firstVisualAt = System.currentTimeMillis(),
                )
                DebugLogger.log(
                    "BLANK_RECOVERY_NOT_BLANK",
                    "sessionId=${session.sessionId} | probe=$probeNumber"
                )
                return@evaluateReadiness
            }

            if (probeNumber == 1) {
                // Second probe after delay to confirm
                val confirmAction = Runnable {
                    if (isViewValid(view, targetUrl)) {
                        verifyAndRecover(view, targetUrl, probeNumber = 2)
                    } else {
                        state = BlankRecoveryState.MONITORING
                    }
                }
                mainHandler?.postDelayed(confirmAction, VERIFICATION_DELAY_MS)
            } else {
                // Confirmed blank — start recovery steps
                executeRecoverySequence(view, targetUrl)
            }
        }
    }

    private fun executeRecoverySequence(view: WebView, targetUrl: String) {
        // Step 1: Visual refresh (non-destructive)
        DebugLogger.log(
            "BLANK_RECOVERY_VISUAL_REFRESH",
            "sessionId=${session.sessionId} | url=${targetUrl.substringBefore('?')}"
        )
        view.evaluateJavascript(VISUAL_REFRESH_JS, null)

        // Check after visual refresh
        val checkAction = Runnable {
            if (!isViewValid(view, targetUrl)) {
                state = BlankRecoveryState.MONITORING
                return@Runnable
            }
            evaluateReadiness(view) { signals ->
                if (signals != null && !isScreenBlank(signals)) {
                    state = BlankRecoveryState.RECOVERED
                    session.loadState = BrowserLoadState.Interactive(targetUrl, System.currentTimeMillis())
                    DebugLogger.log("BLANK_RECOVERY_VISUAL_REFRESH_OK", "sessionId=${session.sessionId}")
                    return@evaluateReadiness
                }
                attemptSoftReload(view, targetUrl)
            }
        }
        mainHandler?.postDelayed(checkAction, VERIFICATION_DELAY_MS)
    }

    private fun attemptSoftReload(view: WebView, targetUrl: String) {
        if (softReloadCount >= MAX_SOFT_RELOADS) {
            attemptCacheBypassReload(view, targetUrl)
            return
        }
        softReloadCount++
        state = BlankRecoveryState.SOFT_RELOAD
        session.loadState = BrowserLoadState.Recovering(targetUrl, state)

        DebugLogger.log(
            "BLANK_RECOVERY_SOFT_RELOAD",
            "sessionId=${session.sessionId} | attempt=$softReloadCount | url=${targetUrl.substringBefore('?')}"
        )
        view.reload()

        // Verify after reload settles
        val verifyAction = Runnable {
            if (!isViewValid(view, targetUrl)) {
                state = BlankRecoveryState.MONITORING
                return@Runnable
            }
            evaluateReadiness(view) { signals ->
                if (signals != null && !isScreenBlank(signals)) {
                    state = BlankRecoveryState.RECOVERED
                    session.loadState = BrowserLoadState.Interactive(targetUrl, System.currentTimeMillis())
                    DebugLogger.log("BLANK_RECOVERY_SOFT_RELOAD_OK", "sessionId=${session.sessionId}")
                    return@evaluateReadiness
                }
                attemptCacheBypassReload(view, targetUrl)
            }
        }
        mainHandler?.postDelayed(verifyAction, VERIFICATION_DELAY_MS * 2)
    }

    private fun attemptCacheBypassReload(view: WebView, targetUrl: String) {
        DebugLogger.log(
            "BLANK_RECOVERY_CACHE_BYPASS",
            "sessionId=${session.sessionId} | url=${targetUrl.substringBefore('?')}"
        )
        val headers = mapOf("Cache-Control" to "no-cache", "Pragma" to "no-cache")
        view.loadUrl(targetUrl, headers)

        val checkCacheAction = Runnable {
            if (!isViewValid(view, targetUrl)) {
                state = BlankRecoveryState.MONITORING
                return@Runnable
            }
            evaluateReadiness(view) { signals ->
                if (signals != null && !isScreenBlank(signals)) {
                    state = BlankRecoveryState.RECOVERED
                    session.loadState = BrowserLoadState.Interactive(targetUrl, System.currentTimeMillis())
                    DebugLogger.log("BLANK_RECOVERY_CACHE_BYPASS_OK", "sessionId=${session.sessionId}")
                    return@evaluateReadiness
                }
                attemptProfileSwitch(view, targetUrl)
            }
        }
        mainHandler?.postDelayed(checkCacheAction, VERIFICATION_DELAY_MS * 2)
    }

    private fun attemptProfileSwitch(view: WebView, targetUrl: String) {
        if (profileSwitchCount >= MAX_PROFILE_SWITCHES) {
            attemptHardRecreation(view, targetUrl)
            return
        }
        profileSwitchCount++
        state = BlankRecoveryState.PROFILE_SWITCH
        session.loadState = BrowserLoadState.Recovering(targetUrl, state)

        val currentProfileType = session.compatibilityProfileOverride
            ?: BrowserCompatibilityRegistry.profileFor(targetUrl).type
        val switchTo = if (currentProfileType == ProfileType.SAFE_RECOVERY) {
            ProfileType.DEFAULT_MOBILE
        } else {
            ProfileType.SAFE_RECOVERY
        }

        DebugLogger.log(
            "BLANK_RECOVERY_PROFILE_SWITCH",
            "sessionId=${session.sessionId} | from=$currentProfileType | to=$switchTo"
        )
        onProfileSwitch(session, switchTo)

        val verifyProfileAction = Runnable {
            if (!isViewValid(view, targetUrl)) {
                state = BlankRecoveryState.MONITORING
                return@Runnable
            }
            evaluateReadiness(view) { signals ->
                if (signals != null && !isScreenBlank(signals)) {
                    state = BlankRecoveryState.RECOVERED
                    session.loadState = BrowserLoadState.Interactive(targetUrl, System.currentTimeMillis())
                    DebugLogger.log("BLANK_RECOVERY_PROFILE_SWITCH_OK", "sessionId=${session.sessionId}")
                    return@evaluateReadiness
                }
                attemptHardRecreation(view, targetUrl)
            }
        }
        mainHandler?.postDelayed(verifyProfileAction, VERIFICATION_DELAY_MS * 2)
    }

    private fun attemptHardRecreation(view: WebView, targetUrl: String) {
        if (hardRecreationCount >= MAX_HARD_RECREATIONS) {
            state = BlankRecoveryState.GAVE_UP
            val failure = BrowserFailure.SiteBlockedWebView
            session.lastFailure = failure
            session.loadState = BrowserLoadState.Failed(targetUrl, failure)
            DebugLogger.log(
                "BLANK_RECOVERY_GAVE_UP",
                "sessionId=${session.sessionId} | url=${targetUrl.substringBefore('?')}"
            )
            return
        }
        hardRecreationCount++
        state = BlankRecoveryState.HARD_RECREATION
        session.loadState = BrowserLoadState.Recovering(targetUrl, state)

        // Save state before destruction
        val snapshot = captureSnapshot(view, targetUrl)
        lastSnapshot = snapshot

        DebugLogger.log(
            "BLANK_RECOVERY_HARD_RECREATION",
            "sessionId=${session.sessionId} | url=${targetUrl.substringBefore('?')} | " +
                "scrollY=${snapshot.scrollY} | historySize=${snapshot.historyUrls.size}"
        )
        onHardRecreation(session, snapshot)
    }

    // ── Helpers ────────────────────────────────────────────────────────

    private fun captureSnapshot(view: WebView, url: String): BlankRecoverySnapshot {
        val historyUrls = mutableListOf<String>()
        val list = view.copyBackForwardList()
        for (i in 0 until list.size) {
            list.getItemAtIndex(i)?.url?.let { historyUrls.add(it) }
        }
        val profile = session.compatibilityProfileOverride
            ?.let(BrowserCompatibilityRegistry::profileForType)
            ?: BrowserCompatibilityRegistry.profileFor(url)
        val bundle = android.os.Bundle()
        view.saveState(bundle)
        return BlankRecoverySnapshot(
            url = url,
            scrollX = view.scrollX,
            scrollY = view.scrollY,
            historyUrls = historyUrls,
            profileType = profile.type,
            desktopMode = profile.type == ProfileType.DESKTOP_COMPATIBILITY,
            stateBundle = bundle
        )
    }

    private fun isViewValid(view: WebView, expectedUrl: String): Boolean {
        return view.isAttachedToWindow &&
            session.webViewInstance === view &&
            session.recoveryState != RendererRecoveryState.CLOSED &&
            (view.url == expectedUrl || view.url == null)
    }

    /**
     * Evaluates page readiness signals via JavaScript.
     */
    private fun evaluateReadiness(view: WebView, callback: (Map<String, Any?>?) -> Unit) {
        if (!view.isAttachedToWindow) {
            callback(null)
            return
        }
        view.evaluateJavascript(READINESS_CHECK_JS) { raw ->
            if (raw == null || raw == "null") {
                callback(null)
                return@evaluateJavascript
            }
            try {
                val json = raw.trim('"').replace("\\\"", "\"")
                val parsed = org.json.JSONObject(json)
                val signals = mapOf<String, Any?>(
                    "readyState" to parsed.optString("readyState", ""),
                    "hasBody" to parsed.optBoolean("hasBody", false),
                    "bodyHeight" to parsed.optInt("bodyHeight", 0),
                    "hasText" to parsed.optBoolean("hasText", false),
                    "hasMedia" to parsed.optBoolean("hasMedia", false)
                )
                callback(signals)
            } catch (e: Exception) {
                DebugLogger.log("BLANK_RECOVERY_SIGNAL_ERROR", "error=${e.message}")
                callback(null)
            }
        }
    }

    /**
     * Determines if the collected signals indicate a blank screen.
     * A screen is blank when:
     * - readyState is "complete" but there is no visible content, OR
     * - body doesn't exist or has zero height
     */
    private fun isScreenBlank(signals: Map<String, Any?>): Boolean {
        val readyState = signals["readyState"] as? String ?: ""
        val hasBody = signals["hasBody"] as? Boolean ?: false
        val bodyHeight = signals["bodyHeight"] as? Int ?: 0
        val hasText = signals["hasText"] as? Boolean ?: false
        val hasMedia = signals["hasMedia"] as? Boolean ?: false

        // Page still loading — not blank yet
        if (readyState != "complete" && readyState != "interactive") return false

        // No body or zero-height body is blank
        if (!hasBody || bodyHeight <= 0) return true

        // Body exists but has neither text nor media
        return !hasText && !hasMedia
    }
}
