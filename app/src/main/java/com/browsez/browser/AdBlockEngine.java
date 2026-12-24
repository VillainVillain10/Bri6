package com.browsez.browser;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.webkit.WebResourceResponse;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

public final class AdBlockEngine {

    private static final String KEY_WHITELIST = "adblock_whitelist";
    private static final byte[] EMPTY_BYTES = new byte[0];

    private static final Set<String> TRACKING_PARAMS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid",
                    "mc_cid", "mc_eid", "igshid", "igsh", "yclid", "_openstat",
                    "rb_clickid", "s_cid", "vero_id", "vero_conv", "wickedid",
                    "ref_src", "ref_url", "spm", "scm", "si", "feature",
                    "oly_anon_id", "oly_enc_id", "mkt_tok", "trk", "trkCampaign",
                    "sc_campaign", "sc_channel", "sc_content", "sc_medium", "sc_outcome", "sc_geo"
            ))
    );

    private volatile Set<String> blockedHosts = Collections.emptySet();
    private final Set<String> whitelist = ConcurrentHashMap.newKeySet();
    private final SharedPreferences sp;
    private volatile int ruleCount = 0;

    public AdBlockEngine(Context ctx, SharedPreferences sp, ExecutorService loader) {
        this.sp = sp;
        Set<String> saved = sp.getStringSet(KEY_WHITELIST, null);
        if (saved != null) {
            for (String h : saved) {
                if (h != null && !h.trim().isEmpty()) {
                    whitelist.add(h.trim().toLowerCase(Locale.US));
                }
            }
        }
        loader.execute(() -> loadBlocklist(ctx.getApplicationContext()));
    }

    private void loadBlocklist(Context ctx) {
        Set<String> set = new HashSet<>(512);
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(ctx.getAssets().open("blocklist.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                String s = line.trim().toLowerCase(Locale.US);
                if (s.isEmpty() || s.startsWith("#")) continue;
                set.add(s);
            }
        } catch (Exception ignored) { }
        blockedHosts = Collections.unmodifiableSet(set);
        ruleCount = set.size();
    }

    public int getRuleCount() { return ruleCount; }

    public boolean isSiteWhitelisted(String pageHost) {
        if (pageHost == null || pageHost.isEmpty()) return false;
        return whitelist.contains(pageHost.toLowerCase(Locale.US));
    }

    public void setSiteWhitelisted(String pageHost, boolean allow) {
        if (pageHost == null || pageHost.isEmpty()) return;
        String norm = pageHost.toLowerCase(Locale.US);
        if (allow) whitelist.add(norm);
        else whitelist.remove(norm);
        sp.edit().putStringSet(KEY_WHITELIST, new HashSet<>(whitelist)).apply();
    }

    public int getWhitelistCount() { return whitelist.size(); }

    public void clearWhitelist() {
        whitelist.clear();
        sp.edit().remove(KEY_WHITELIST).apply();
    }

    public boolean shouldBlock(String requestUrl, String pageHost) {
        if (requestUrl == null || requestUrl.isEmpty()) return false;
        if (pageHost != null && isSiteWhitelisted(pageHost)) return false;
        Set<String> rules = blockedHosts;
        if (rules.isEmpty()) return false;

        String host = extractHostFast(requestUrl);
        if (host == null || host.isEmpty()) return false;

        String lower = host.toLowerCase(Locale.US);
        if (pageHost != null && lower.equalsIgnoreCase(pageHost)) return false;
        String candidate = lower;
        while (candidate.contains(".")) {
            if (rules.contains(candidate)) return true;
            int dot = candidate.indexOf('.');
            if (dot < 0 || dot + 1 >= candidate.length()) break;
            candidate = candidate.substring(dot + 1);
        }
        return false;
    }

    public static boolean isBlockedAppRedirect(String url) {
        if (url == null) return false;
        String low = url.trim().toLowerCase(Locale.US);
        return low.startsWith("intent://")
                || low.startsWith("market://")
                || low.startsWith("play.google.com/store")
                || low.startsWith("https://play.google.com/store/apps")
                || low.startsWith("http://play.google.com/store/apps");
    }

    public static String extractHostFast(String url) {
        if (url == null) return null;
        int schemeEnd = url.indexOf("://");
        if (schemeEnd < 0) return null;
        int start = schemeEnd + 3;
        int len = url.length();
        if (start >= len) return null;
        int end = start;
        while (end < len) {
            char c = url.charAt(end);
            if (c == '/' || c == '?' || c == '#' || c == ':') break;
            end++;
        }
        String part = url.substring(start, end);
        int at = part.lastIndexOf('@');
        if (at >= 0) part = part.substring(at + 1);
        return part;
    }

    public static String stripTrackingParams(String url) {
        if (url == null || !url.contains("?")) return url;
        try {
            Uri uri = Uri.parse(url);
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) return url;
            Set<String> names = uri.getQueryParameterNames();
            if (names == null || names.isEmpty()) return url;
            boolean changed = false;
            for (String name : names) {
                String low = name.toLowerCase(Locale.US);
                if (low.startsWith("utm_") || TRACKING_PARAMS.contains(low)) {
                    changed = true;
                    break;
                }
            }
            if (!changed) return url;
            Uri.Builder builder = uri.buildUpon().clearQuery();
            for (String name : names) {
                String low = name.toLowerCase(Locale.US);
                if (low.startsWith("utm_") || TRACKING_PARAMS.contains(low)) continue;
                for (String val : uri.getQueryParameters(name)) {
                    builder.appendQueryParameter(name, val);
                }
            }
            return builder.build().toString();
        } catch (Exception e) {
            return url;
        }
    }

    public static WebResourceResponse emptyBlockedResponse() {
        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(EMPTY_BYTES));
    }

    public static WebResourceResponse gateBlockedResponse() {
        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(EMPTY_BYTES));
    }

    public static String cosmeticAdCss() {
        return "ins.adsbygoogle,[id^='google_ads_iframe'],[id^='div-gpt-ad'],.adsbygoogle,"
                + ".sponsored-content,.ad-banner,.ad-container,.ad-slot,.taboola-widget,"
                + "#taboola-below-article-thumbnails,.OUTBRAIN,.mgbox,[data-ad-slot],"
                + "iframe[src*='doubleclick.net'],iframe[src*='googlesyndication.com'],"
                + "iframe[src*='taboola.com'],iframe[src*='outbrain.com']{"
                + "display:none!important;visibility:hidden!important;height:0!important;min-height:0!important;}";
    }

    public static String darkReaderCss() {
        return "html{filter:invert(0.91) hue-rotate(180deg)!important;background:#0d0f14!important;color-scheme:dark!important;}"
                + "img,video,picture,canvas,svg,iframe,[style*='background-image']{"
                + "filter:invert(1) hue-rotate(180deg)!important;}";
    }

    public static String cookieBannerCss() {
        return "#onetrust-banner-sdk,#onetrust-consent-sdk,.onetrust-pc-dark-filter,"
                + "#CybotCookiebotDialog,#CybotCookiebotDialogBodyUnderlay,"
                + ".fc-consent-root,.qc-cmp2-container,#sp_message_container_,"
                + "[id^='sp_message_container'],.cc-window,.cc-banner,.cookie-banner,"
                + ".cookie-consent,.cookie-notice,#cookie-banner,#cookie-notice,"
                + "#didomi-host,#usercentrics-root,.truste_overlay,.truste_box_overlay{"
                + "display:none!important;visibility:hidden!important;pointer-events:none!important;}"
                + "html,body{overflow:auto!important;}";
    }

    public static String buildCustomHideCss(List<String> selectors) {
        if (selectors == null || selectors.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < selectors.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(selectors.get(i));
        }
        sb.append("{display:none!important;visibility:hidden!important;}");
        return sb.toString();
    }

    public static String readerModeJs() {
        return "(function(){try{"
                + "var art=document.querySelector('article,main,[role=\"main\"],.post-content,.article-body')||document.body;"
                + "var title=document.title||'Reader';"
                + "var ps=art.querySelectorAll('h1,h2,h3,p,blockquote,li,pre');"
                + "var html='<h1 style=\"font-size:24px;line-height:1.3;margin-bottom:16px;\">'+title+'</h1>';"
                + "for(var i=0;i<ps.length;i++){var t=ps[i].innerText.trim();if(t.length>15){html+='<p style=\"margin:0 0 14px;line-height:1.72;font-size:17px;\">'+t.replace(/</g,'&lt;')+'</p>';}}"
                + "document.head.innerHTML='<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>body{background:#0b0d12;color:#e2e8f0;font-family:system-ui,-apple-system,sans-serif;max-width:680px;margin:0 auto;padding:24px 20px 80px;}</style>';"
                + "document.body.innerHTML=html;"
                + "}catch(e){}})();";
    }

    public static String elementPickerJs() {
        return "(function(){if(window.__bzPicker)return;window.__bzPicker=true;"
                + "var h=function(e){e.preventDefault();e.stopPropagation();"
                + "var el=e.target;if(!el||el===document.body||el===document.documentElement)return;"
                + "var sel=el.id?('#'+CSS.escape(el.id)):(el.tagName.toLowerCase()+(el.className&&typeof el.className==='string'?'.'+el.className.trim().split(/\\s+/).slice(0,2).map(function(c){return CSS.escape(c);}).join('.'):''));"
                + "el.style.setProperty('display','none','important');"
                + "document.removeEventListener('click',h,true);window.__bzPicker=false;"
                + "if(window.BrowseZBridge&&window.BrowseZBridge.onElementBlocked){window.BrowseZBridge.onElementBlocked(sel);}};"
                + "document.addEventListener('click',h,true);})();";
    }

    public static String mediaSnifferJs() {
        return "(function(){try{if(!window.BrowseZBridge)return;"
                + "var vids=document.querySelectorAll('video,video source,audio,audio source');"
                + "for(var i=0;i<vids.length;i++){var u=vids[i].currentSrc||vids[i].src;if(u&&u.indexOf('http')===0){"
                + "var k=u.indexOf('.m3u8')>=0?'HLS':'VIDEO';"
                + "window.BrowseZBridge.onMediaFound(u,document.title||'Video',k,k==='HLS'?'application/x-mpegURL':'video/mp4','Stream');}}"
                + "var imgs=document.querySelectorAll('img');"
                + "var c=0;for(var j=0;j<imgs.length&&c<40;j++){var im=imgs[j];var s=im.currentSrc||im.src;"
                + "if(s&&s.indexOf('http')===0&&(im.naturalWidth>=180||im.width>=180)){"
                + "window.BrowseZBridge.onMediaFound(s,im.alt||'Image','IMAGE','image/jpeg',(im.naturalWidth||0)+'x'+(im.naturalHeight||0));c++;}}"
                + "}catch(e){}})();";
    }
}
