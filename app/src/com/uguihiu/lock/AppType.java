package com.uguihiu.lock;

/** The four whitelist slots, in display order. Defaults are all enabled in Prefs. */
public enum AppType {
    WECHAT("wechat", R.string.app_wechat, "微", 0xFF1FA463),
    PHONE("phone", R.string.app_phone, "电", 0xFF2F80ED),
    CONTACTS("contacts", R.string.app_contacts, "联", 0xFFE0912F),
    CAMERA("camera", R.string.app_camera, "相", 0xFF5B6B7C);

    public final String key;
    public final int labelRes;
    public final String glyph;
    public final int color;

    AppType(String key, int labelRes, String glyph, int color) {
        this.key = key;
        this.labelRes = labelRes;
        this.glyph = glyph;
        this.color = color;
    }
}
