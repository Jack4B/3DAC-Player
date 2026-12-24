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
     * Starts installing a new version of this app, [size] bytes sent with writeUpdate. [installer]: whom
     * the system should name as the one that installed it. [relaunch]: open the app when it is done.
     * Returns an empty text, or what went wrong.
     */
    String beginUpdate(long size, int userId, String installer, boolean relaunch) = 3;

    boolean writeUpdate(in byte[] chunk) = 4;

    /** Waits for the system; its answer ("Success" or the reason). This app is closed before that. */
    String finishUpdate() = 5;

    /**
     * Terminates the UserService cleanly when unbound (Shizuku standard destroy transaction ID).
     */
    void destroy() = 16777114;
}
