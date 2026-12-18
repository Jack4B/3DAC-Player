package pl.radiodrive.app.system;

interface ISonoraShizukuService {
    /**
     * Applies sanctioned ADB-shell battery/background exemptions for Sonora
     * (deviceidle whitelist + RUN_ANY_IN_BACKGROUND + WAKE_LOCK).
     */
    String applyOemBackgroundGuard(String packageName) = 1;

    /**
     * Collects read-only Bluetooth A2DP codec and AudioFlinger output route diagnostics.
     */
    String inspectAudioHardwareDump() = 2;

    /**
     * Terminates the UserService cleanly when unbound (Shizuku standard destroy transaction ID).
     */
    void destroy() = 16777114;
}
