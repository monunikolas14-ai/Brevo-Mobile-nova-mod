package com.enrp.launcher.config;

public class Config {
    public static final String APK_FILE_NAME = "endless.apk";
    public static final String URL_RE_CAPTCHA = "";
    private static final String URL_DONATE = com.enrp.launcher.endless.EndlessConfig.WEBSITE_URL;

    public static final String RESOURCE_SERVER_URL = com.enrp.launcher.endless.EndlessConfig.CACHE_BASE_URL;
    public static final String FORUM_URL = com.enrp.launcher.endless.EndlessConfig.WEBSITE_URL;
    public static final String DONATE_URL = com.enrp.launcher.endless.EndlessConfig.WEBSITE_URL;

    public static final String DISCORD_URI = com.enrp.launcher.endless.EndlessConfig.DISCORD_URL;
    public static final String VK_URI = com.enrp.launcher.endless.EndlessConfig.WEBSITE_URL;
    public static final String YOU_TUBE_URI = com.enrp.launcher.endless.EndlessConfig.WEBSITE_URL;
    public static final String TELEGRAM_URI = com.enrp.launcher.endless.EndlessConfig.TELEGRAM_URL;

    public static final String NATIVE_SETTINGS_FILE_PATH = "/SAMP/settings.ini";
    public static final String SETTINGS_FILE_PATH = "/gta_sa.set";

    public static String createBillingUri(String serverId, String serverName, String sum, String nickname, String mail, String captcha) {
        return URL_DONATE; // ENDLESS: donations go to EndlessConfig.WEBSITE_URL
    }
}