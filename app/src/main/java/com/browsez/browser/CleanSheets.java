package com.browsez.browser;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.FileProvider;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * CleanSheets — Full Native BottomSheet UI for BrowseZ v3.3.4.
 * Includes:
 * - Essential 3x4 Quick Menu (+ Quick Strip, Long-Press Night Mode, Full Tools)
 * - Full Downloads Manager (Categories, Live Squiggly Waves, Batch/Pattern, Import/Export, RSS, Open, Properties MD5/SHA-256, Refresh Link, Subtitles)
 * - Confirm Download Dialog (UI-thread-safe URL syntax check, Referer, 1-32 parts, Now / Paused / Delay 5m)
 * - Media Sniffer (+ yt-dlp MP4 / MP3)
 * - Privacy Shield, Tabs, Bookmarks, History, Offline Pages, Long-Press Menu
 * - Complete Settings (Appearance, Browsing, Downloader, Video Sites, Privacy, Backup/Restore, Credits)
 * - 2-Option Exit & Clear Data Dialog
 */
public final class CleanSheets {

    private static final ExecutorService SHEET_BG = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());

    public interface Host {
        Prefs getPrefs();
        Prefs.Palette getPalette();
        BrowserStore getStore();
        TabManager getTabManager();
        AdBlockEngine getAdBlock();
        DownloadManagerEngine getDownloader();
        MediaSniffer getMediaSniffer();
        String getCurrentUrl();
        String getCurrentTitle();
        void onOpenUrl(String url, boolean newTab, boolean isPrivate);
        void onThemeChanged();
        void onRefreshPage();
        void onToggleDesktop();
        void onToggleDarkPages();
        void onToggleNightTint();
        void onToggleNoImages();
        void onToggleReaderMode();
        void onToggleReadAloud();
        void onFindInPage();
        void onSavePdf();
        void onSaveOfflineArchive();
        void onOpenOfflineFile(File file);
        void onTakeScreenshot();
        void onTranslatePage();
        void onAddToHomeScreen();
        void onToggleElementBlocker();
        void onClearSiteData();
        void onClearCache();
        void onPickDownloadFolder();
        void onOpenPlayer(String url, String title, String referer, String cookie);
        void onSwitchTab(int index);
        void onCloseTab(int index);
        void onBurnAllTabs();
        void onStartAppExit();
        void onShowToast(String msg);
        void onExitWithClear(boolean clearHistory, boolean clearCache, boolean clearCookies, boolean closeTabs);
    }

    private CleanSheets() { }

    // -------------------------------------------------------------------------
    // Native Bottom-Sheet Dialog Shell (Zero Material Dependency)
    // -------------------------------------------------------------------------

    private static Dialog createSheet(Activity act, Prefs.Palette pal, LinearLayout content) {
        Dialog dlg = new Dialog(act, R.style.Theme_BrowseZ_Dialog);
        dlg.setCanceledOnTouchOutside(true);

        FrameLayout scrim = new FrameLayout(act);
        scrim.setBackgroundColor(Color.argb(135, 0, 0, 0));
        scrim.setOnClickListener(v -> dlg.dismiss());

        FrameLayout wrapper = new FrameLayout(act);
        wrapper.setClickable(true);
        wrapper.setBackground(UiDrawables.topRoundRect(pal.sheetBg, UiDrawables.dp(act, 24), UiDrawables.dp(act, 1), pal.border));
        int padH = UiDrawables.dp(act, 16);
        int padTop = UiDrawables.dp(act, 10);
        int padBot = UiDrawables.dp(act, 20);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(padH, padTop, padH, padBot);
        root.addView(UiDrawables.makeDragPill(act, pal));

        ScrollView scroll = new ScrollView(act);
        scroll.setFillViewport(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.addView(content);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = UiDrawables.dp(act, 8);
        root.addView(scroll, sp);

        wrapper.addView(root);
        int maxH = (int) (act.getResources().getDisplayMetrics().heightPixels * 0.86f);
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        wrapper.setLayoutParams(wp);
        wrapper.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t > maxH) {
                ViewGroup.LayoutParams cur = v.getLayoutParams();
                cur.height = maxH;
                v.setLayoutParams(cur);
            }
        });
        scrim.addView(wrapper, wp);

        dlg.setContentView(scrim);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.setGravity(Gravity.BOTTOM);
        }
        dlg.setOnShowListener(di -> {
            wrapper.setTranslationY(UiDrawables.dp(act, 96));
            wrapper.setAlpha(0f);
            wrapper.animate().translationY(0f).alpha(1f).setDuration(220).start();
        });
        return dlg;
    }

    private static LinearLayout makeColumn(Activity act) {
        LinearLayout ll = new LinearLayout(act);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return ll;
    }

    private static LinearLayout makeHeader(Activity act, Prefs.Palette pal, String title, String subtitle, Runnable onClose) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = UiDrawables.dp(act, 12);
        row.setLayoutParams(rp);

        LinearLayout titles = new LinearLayout(act);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titles.addView(UiDrawables.makeLabel(act, title, 18f, pal.textPrimary, true));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = UiDrawables.makeLabel(act, subtitle, 12f, pal.textSecondary, false);
            sub.setMaxLines(1);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            titles.addView(sub);
        }
        row.addView(titles, tp);

        ImageView closeBtn = UiDrawables.makeIconBtn(act, R.drawable.ic_close, pal.textSecondary, 36, 8, "Close");
        closeBtn.setBackground(UiDrawables.rippleRound(act, pal.surfaceElevated, 18f, pal.border, pal.isLight));
        closeBtn.setOnClickListener(v -> { if (onClose != null) onClose.run(); });
        row.addView(closeBtn);
        return row;
    }

    private static LinearLayout makeToggleRow(Activity act, Prefs.Palette pal, String title, String desc,
                                              boolean checked, java.util.function.Consumer<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = UiDrawables.dp(act, 12);
        row.setPadding(pad, UiDrawables.dp(act, 10), pad, UiDrawables.dp(act, 10));
        row.setBackground(UiDrawables.roundRect(pal.surfaceElevated, UiDrawables.dp(act, 14), UiDrawables.dp(act, 1), pal.border));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = UiDrawables.dp(act, 8);
        row.setLayoutParams(rp);

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(UiDrawables.makeLabel(act, title, 14f, pal.textPrimary, true));
        if (desc != null && !desc.isEmpty()) {
            col.addView(UiDrawables.makeLabel(act, desc, 11.5f, pal.textSecondary, false));
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        SwitchCompat sw = new SwitchCompat(act);
        sw.setChecked(checked);
        UiDrawables.styleSwitch(sw, pal);
        sw.setOnCheckedChangeListener((b, isChecked) -> {
            if (onToggle != null) onToggle.accept(isChecked);
        });
        row.addView(sw);
        return row;
    }

    private static LinearLayout makeActionRow(Activity act, Prefs.Palette pal, String title, String subtitle, Runnable onClick) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.VERTICAL);
        int pad = UiDrawables.dp(act, 12);
        row.setPadding(pad, UiDrawables.dp(act, 10), pad, UiDrawables.dp(act, 10));
        row.setBackground(UiDrawables.rippleRound(act, pal.surfaceElevated, 14f, pal.border, pal.isLight));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = UiDrawables.dp(act, 8);
        row.setLayoutParams(rp);

        TextView t = UiDrawables.makeLabel(act, title, 14f, pal.textPrimary, true);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = UiDrawables.makeLabel(act, subtitle, 11.5f, pal.textSecondary, false);
            s.setMaxLines(1);
            s.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            row.addView(s);
        }
        row.setOnClickListener(v -> { if (onClick != null) onClick.run(); });
        return row;
    }

    private static EditText makeInput(Activity act, Prefs.Palette pal, String hint, String value) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setText(value == null ? "" : value);
        et.setTextColor(pal.textPrimary);
        et.setHintTextColor(pal.textSecondary);
        et.setTextSize(13.5f);
        et.setSingleLine(true);
        int p = UiDrawables.dp(act, 12);
        et.setPadding(p, UiDrawables.dp(act, 10), p, UiDrawables.dp(act, 10));
        et.setBackground(UiDrawables.roundRect(pal.surfaceElevated, UiDrawables.dp(act, 12), UiDrawables.dp(act, 1), pal.border));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiDrawables.dp(act, 10);
        et.setLayoutParams(lp);
        return et;
    }

    private static void copyToClipboard(Activity act, Host host, String text, String label) {
        ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && text != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            host.onShowToast("Copied to clipboard");
        }
    }

    private static String readClipboard(Activity act) {
        try {
            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(act);
                return cs == null ? "" : cs.toString();
            }
        } catch (Exception ignored) { }
        return "";
    }

    // -------------------------------------------------------------------------
    // 1. Shield Sheet
    // -------------------------------------------------------------------------

    public static void showShieldSheet(Activity act, Host host) {
        Prefs prefs = host.getPrefs();
        Prefs.Palette pal = host.getPalette();
        AdBlockEngine ab = host.getAdBlock();
        String url = host.getCurrentUrl();
        String siteHost = AdBlockEngine.extractHostFast(url);

        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];
        col.addView(makeHeader(act, pal, "Privacy Shield",
                siteHost.isEmpty() ? "Global Protection Active" : siteHost, () -> ref[0].dismiss()));

        TextView stats = UiDrawables.makeLabel(act,
                "Blocked today: " + prefs.getBlockedToday() + "  •  Total blocked: " + prefs.getBlockedTotal()
                        + "  •  Rules: " + ab.getRuleCount(),
                12f, pal.accent, true);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.bottomMargin = UiDrawables.dp(act, 12);
        col.addView(stats, sp);

        col.addView(makeToggleRow(act, pal, "Ad & Tracker Blocker", "Blocks ad networks, popups & analytics",
                prefs.isAdBlockEnabled(), v -> {
                    prefs.setAdBlockEnabled(v);
                    host.onRefreshPage();
                }));

        if (!siteHost.isEmpty()) {
            boolean whitelisted = ab.isSiteWhitelisted(siteHost);
            col.addView(makeToggleRow(act, pal, "Pause Shield on " + siteHost, "Temporarily allow ads on this site",
                    whitelisted, v -> {
                        ab.setSiteWhitelisted(siteHost, v);
                        host.onRefreshPage();
                    }));
        }

        col.addView(makeToggleRow(act, pal, "Hide Cookie Banners", "Auto-hides consent overlays",
                prefs.isBlockCookieBanners(), v -> {
                    prefs.setBlockCookieBanners(v);
                    host.onRefreshPage();
                }));

        col.addView(makeToggleRow(act, pal, "Clean Tracking URLs", "Strips utm_*, fbclid, gclid parameters",
                prefs.isCleanTrackingUrls(), prefs::setCleanTrackingUrls));

        col.addView(makeToggleRow(act, pal, "Block App Redirects", "Stops forced external app handoffs",
                prefs.isBlockAppRedirects(), prefs::setBlockAppRedirects));

        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView pickerBtn = UiDrawables.makePillButton(act, "Hide Element", false, pal);
        pickerBtn.setOnClickListener(v -> {
            ref[0].dismiss();
            host.onToggleElementBlocker();
        });
        TextView dnsBtn = UiDrawables.makePillButton(act, "Private DNS", true, pal);
        dnsBtn.setOnClickListener(v -> {
            ref[0].dismiss();
            PrivacySecurityHelper.openSystemPrivateDns(act, "dns.adguard-dns.com");
        });
        LinearLayout.LayoutParams bp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bp1.rightMargin = UiDrawables.dp(act, 8);
        btns.addView(pickerBtn, bp1);
        btns.addView(dnsBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(btns);

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    // -------------------------------------------------------------------------
    // 2. Essential 3x4 Quick Menu Sheet (+ Quick Strip + Full Tools + Long-Press Night Mode)
    // -------------------------------------------------------------------------

    public static void showMenuSheet(Activity act, Host host) {
        Prefs prefs = host.getPrefs();
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        col.addView(makeHeader(act, pal, "Quick Menu", "BrowseZ v3.3.4", () -> ref[0].dismiss()));

        // Top Quick Strip: Ads | Media | Theme | Night
        LinearLayout strip = new LinearLayout(act);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.bottomMargin = UiDrawables.dp(act, 12);
        strip.setLayoutParams(stp);

        TextView adsChip = UiDrawables.makeChip(act,
                prefs.isAdBlockEnabled() ? "Ads: ON" : "Ads: OFF",
                pal.surfaceElevated, prefs.isAdBlockEnabled() ? pal.ok : pal.textSecondary, pal.border);
        adsChip.setOnClickListener(v -> {
            prefs.setAdBlockEnabled(!prefs.isAdBlockEnabled());
            ref[0].dismiss();
            host.onRefreshPage();
            host.onShowToast(prefs.isAdBlockEnabled() ? "Ad Shield ON" : "Ad Shield OFF");
        });

        int mediaCount = host.getMediaSniffer().getTotalCount();
        TextView avChip = UiDrawables.makeChip(act,
                mediaCount > 0 ? "Media (" + mediaCount + ")" : "Media",
                pal.surfaceElevated, mediaCount > 0 ? pal.accent : pal.textSecondary, pal.border);
        avChip.setOnClickListener(v -> {
            ref[0].dismiss();
            showMediaPreviewSheet(act, host, MediaSniffer.TYPE_VIDEO);
        });

        String nextTheme = "light".equals(prefs.getTheme()) ? "oled" : "light";
        TextView themeChip = UiDrawables.makeChip(act,
                "light".equals(prefs.getTheme()) ? "Light" : "Dark",
                pal.surfaceElevated, pal.textPrimary, pal.border);
        themeChip.setOnClickListener(v -> {
            prefs.setTheme(nextTheme);
            ref[0].dismiss();
            host.onThemeChanged();
        });

        TextView nightChip = UiDrawables.makeChip(act,
                prefs.isWarmNightTint() ? "Night: ON" : "Night",
                pal.surfaceElevated, prefs.isWarmNightTint() ? pal.warn : pal.textSecondary, pal.border);
        nightChip.setOnClickListener(v -> {
            prefs.setWarmNightTint(!prefs.isWarmNightTint());
            ref[0].dismiss();
            host.onToggleNightTint();
        });

        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cp.rightMargin = UiDrawables.dp(act, 5);
        strip.addView(adsChip, cp);
        strip.addView(avChip, new LinearLayout.LayoutParams(cp));
        strip.addView(themeChip, new LinearLayout.LayoutParams(cp));
        strip.addView(nightChip, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(strip);

        // 3x4 Essential Grid
        GridLayout grid = new GridLayout(act);
        grid.setColumnCount(4);
        grid.setUseDefaultMargins(false);

        addMenuTile(act, pal, grid, R.drawable.ic_download, "Downloads", () -> {
            ref[0].dismiss();
            showDownloadsSheet(act, host);
        }, null);
        addMenuTile(act, pal, grid, R.drawable.ic_star, "Bookmarks", () -> {
            ref[0].dismiss();
            showBookmarksSheet(act, host);
        }, null);
        addMenuTile(act, pal, grid, R.drawable.ic_history, "History", () -> {
            ref[0].dismiss();
            showHistorySheet(act, host);
        }, null);
        addMenuTile(act, pal, grid, R.drawable.ic_incognito, "Private Tab", () -> {
            ref[0].dismiss();
            host.onOpenUrl("", true, true);
        }, null);

        addMenuTile(act, pal, grid, R.drawable.ic_desktop, "Desktop", () -> {
            ref[0].dismiss();
            host.onToggleDesktop();
        }, null);
        addMenuTile(act, pal, grid, R.drawable.ic_shield, "Night Mode", () -> {
            boolean next = !prefs.isDarkPages();
            prefs.setDarkPages(next);
            prefs.setWarmNightTint(next);
            ref[0].dismiss();
            host.onToggleNightTint();
            host.onToggleDarkPages();
            host.onShowToast(next ? "Night Mode ON (long-press to adjust)" : "Night Mode OFF");
        }, () -> {
            ref[0].dismiss();
            showNightModeAdjustSheet(act, host);
        });
        addMenuTile(act, pal, grid, R.drawable.ic_search, "Find Page", () -> {
            ref[0].dismiss();
            host.onFindInPage();
        }, null);
        addMenuTile(act, pal, grid, R.drawable.ic_image, "Screenshot", () -> {
            ref[0].dismiss();
            host.onTakeScreenshot();
        }, null);

        addMenuTile(act, pal, grid, R.drawable.ic_offline, "Save Offline", () -> {
            ref[0].dismiss();
            host.onSaveOfflineArchive();
        }, null);
        addMenuTile(act, pal, grid, R.drawable.ic_translate, "Translate", () -> {
            ref[0].dismiss();
            host.onTranslatePage();
        }, null);
        addMenuTile(act, pal, grid, R.drawable.ic_settings, "Settings", () -> {
            ref[0].dismiss();
            showSettingsSheet(act, host);
        }, null);
        addMenuTile(act, pal, grid, R.drawable.ic_close, "Quit", () -> {
            ref[0].dismiss();
            showExitDialog(act, host);
        }, null);

        col.addView(grid);

        // Secondary Page Tools (Row 1)
        col.addView(UiDrawables.makeDivider(act, pal, 10));
        LinearLayout r1 = new LinearLayout(act);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1p.bottomMargin = UiDrawables.dp(act, 6);
        r1.setLayoutParams(r1p);

        TextView pdfBtn = UiDrawables.makeChip(act, "Save PDF", pal.surfaceElevated, pal.textPrimary, pal.border);
        pdfBtn.setOnClickListener(v -> { ref[0].dismiss(); host.onSavePdf(); });
        TextView readerBtn = UiDrawables.makeChip(act, "Reader", pal.surfaceElevated, pal.textPrimary, pal.border);
        readerBtn.setOnClickListener(v -> { ref[0].dismiss(); host.onToggleReaderMode(); });
        TextView ttsBtn = UiDrawables.makeChip(act, "Read Aloud", pal.surfaceElevated, pal.textPrimary, pal.border);
        ttsBtn.setOnClickListener(v -> { ref[0].dismiss(); host.onToggleReadAloud(); });
        TextView noImgBtn = UiDrawables.makeChip(act, prefs.isNoImagesMode() ? "Images: OFF" : "No-Image", pal.surfaceElevated, pal.textPrimary, pal.border);
        noImgBtn.setOnClickListener(v -> {
            prefs.setNoImagesMode(!prefs.isNoImagesMode());
            ref[0].dismiss();
            host.onToggleNoImages();
        });

        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ep.rightMargin = UiDrawables.dp(act, 4);
        r1.addView(pdfBtn, ep);
        r1.addView(readerBtn, new LinearLayout.LayoutParams(ep));
        r1.addView(ttsBtn, new LinearLayout.LayoutParams(ep));
        r1.addView(noImgBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(r1);

        // Secondary Page Tools (Row 2)
        LinearLayout r2 = new LinearLayout(act);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        TextView savedBtn = UiDrawables.makeChip(act, "Saved Pages", pal.surfaceElevated, pal.textPrimary, pal.border);
        savedBtn.setOnClickListener(v -> { ref[0].dismiss(); showOfflinePagesSheet(act, host); });
        TextView homeBtn = UiDrawables.makeChip(act, "Add Home", pal.surfaceElevated, pal.textPrimary, pal.border);
        homeBtn.setOnClickListener(v -> { ref[0].dismiss(); host.onAddToHomeScreen(); });
        TextView elemBtn = UiDrawables.makeChip(act, "Hide Ad", pal.surfaceElevated, pal.textPrimary, pal.border);
        elemBtn.setOnClickListener(v -> { ref[0].dismiss(); host.onToggleElementBlocker(); });
        TextView shareBtn = UiDrawables.makeChip(act, "Share Page", pal.surfaceElevated, pal.textPrimary, pal.border);
        shareBtn.setOnClickListener(v -> {
            ref[0].dismiss();
            String u = host.getCurrentUrl();
            if (u == null || u.isEmpty()) { host.onShowToast("Open a page to share"); return; }
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_TEXT, u);
            try { act.startActivity(Intent.createChooser(share, "Share page")); } catch (Exception ignored) { }
        });

        r2.addView(savedBtn, new LinearLayout.LayoutParams(ep));
        r2.addView(homeBtn, new LinearLayout.LayoutParams(ep));
        r2.addView(elemBtn, new LinearLayout.LayoutParams(ep));
        r2.addView(shareBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(r2);

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    private static void showNightModeAdjustSheet(Activity act, Host host) {
        Prefs prefs = host.getPrefs();
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];
        col.addView(makeHeader(act, pal, "Night Mode Controls", "Warm eye shield & dark webpages", () -> ref[0].dismiss()));
        col.addView(makeToggleRow(act, pal, "Warm Night Tint Overlay", "Reduces blue light at night",
                prefs.isWarmNightTint(), v -> {
                    prefs.setWarmNightTint(v);
                    host.onToggleNightTint();
                }));
        col.addView(makeToggleRow(act, pal, "Force Dark Webpages", "Applies dark reader CSS to bright sites",
                prefs.isDarkPages(), v -> {
                    prefs.setDarkPages(v);
                    host.onToggleDarkPages();
                }));
        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    private static void addMenuTile(Activity act, Prefs.Palette pal, GridLayout grid, int iconRes,
                                    String label, Runnable action, Runnable onLongPress) {
        LinearLayout tile = new LinearLayout(act);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        int pad = UiDrawables.dp(act, 8);
        tile.setPadding(pad, UiDrawables.dp(act, 10), pad, UiDrawables.dp(act, 10));
        tile.setBackground(UiDrawables.rippleRound(act, pal.surfaceElevated, 14f, pal.border, pal.isLight));

        ImageView iv = new ImageView(act);
        iv.setImageResource(iconRes);
        iv.setColorFilter(pal.textPrimary);
        int sz = UiDrawables.dp(act, 22);
        tile.addView(iv, new LinearLayout.LayoutParams(sz, sz));

        TextView tv = UiDrawables.makeLabel(act, label, 11f, pal.textSecondary, false);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = UiDrawables.dp(act, 6);
        tile.addView(tv, lp);

        tile.setOnClickListener(v -> { if (action != null) action.run(); });
        if (onLongPress != null) {
            tile.setOnLongClickListener(v -> { onLongPress.run(); return true; });
        }

        GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
        gp.width = 0;
        gp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        gp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        int m = UiDrawables.dp(act, 4);
        gp.setMargins(m, m, m, m);
        grid.addView(tile, gp);
    }

    // -------------------------------------------------------------------------
    // 3. Full Downloads Manager Sheet (Categories + Batch + Import + RSS + Export + Live Progress)
    // -------------------------------------------------------------------------

    public static void showDownloadsSheet(Activity act, Host host) {
        showDownloadsSheetFiltered(act, host, "all");
    }

    private static void showDownloadsSheetFiltered(Activity act, Host host, String filter) {
        Prefs prefs = host.getPrefs();
        Prefs.Palette pal = host.getPalette();
        DownloadManagerEngine dm = host.getDownloader();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        int activeCnt = dm.getActiveTransfers().size();
        int doneCnt = dm.getCompletedTransfers().size();
        col.addView(makeHeader(act, pal, "Downloads",
                activeCnt + " active  •  " + doneCnt + " completed  •  " + prefs.getDownloadThreads() + " parts",
                () -> ref[0].dismiss()));

        // Category Filter Bar (Horizontal Scroll)
        HorizontalScrollView catScroll = new HorizontalScrollView(act);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout catRow = new LinearLayout(act);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        String[][] cats = {
                {"all", "All"}, {"active", "Active"}, {"done", "Done"},
                {"video", "Video"}, {"audio", "Audio"}, {"image", "Images"}, {"file", "Files"}
        };
        for (String[] c : cats) {
            boolean sel = c[0].equals(filter);
            TextView chip = UiDrawables.makeChip(act, c[1],
                    sel ? pal.accentSoft : pal.surfaceElevated,
                    sel ? pal.accent : pal.textSecondary,
                    sel ? pal.accent : pal.border);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = UiDrawables.dp(act, 6);
            chip.setOnClickListener(v -> {
                ref[0].dismiss();
                showDownloadsSheetFiltered(act, host, c[0]);
            });
            catRow.addView(chip, clp);
        }
        catScroll.addView(catRow);
        LinearLayout.LayoutParams csp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        csp.bottomMargin = UiDrawables.dp(act, 10);
        col.addView(catScroll, csp);

        // Power Tools Bar: + URL | Batch | Import | RSS | Export | Clear
        HorizontalScrollView toolScroll = new HorizontalScrollView(act);
        toolScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout toolRow = new LinearLayout(act);
        toolRow.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.rightMargin = UiDrawables.dp(act, 6);

        TextView addBtn = UiDrawables.makeChip(act, "+ Add URL", pal.accent, Color.WHITE, pal.accent);
        addBtn.setOnClickListener(v -> {
            ref[0].dismiss();
            showDownloadConfirmDialog(act, host, "", "", "", null, host.getCurrentUrl());
        });
        toolRow.addView(addBtn, tp);

        TextView batchBtn = UiDrawables.makeChip(act, "Batch [01-10]", pal.surfaceElevated, pal.textPrimary, pal.border);
        batchBtn.setOnClickListener(v -> {
            ref[0].dismiss();
            showBatchPatternDialog(act, host);
        });
        toolRow.addView(batchBtn, new LinearLayout.LayoutParams(tp));

        TextView importBtn = UiDrawables.makeChip(act, "Import Links", pal.surfaceElevated, pal.textPrimary, pal.border);
        importBtn.setOnClickListener(v -> {
            ref[0].dismiss();
            showImportLinksDialog(act, host);
        });
        toolRow.addView(importBtn, new LinearLayout.LayoutParams(tp));

        TextView rssBtn = UiDrawables.makeChip(act, "RSS Grabber", pal.surfaceElevated, pal.textPrimary, pal.border);
        rssBtn.setOnClickListener(v -> {
            ref[0].dismiss();
            showRssGrabberDialog(act, host);
        });
        toolRow.addView(rssBtn, new LinearLayout.LayoutParams(tp));

        TextView exportBtn = UiDrawables.makeChip(act, "Export", pal.surfaceElevated, pal.textSecondary, pal.border);
        exportBtn.setOnClickListener(v -> {
            String txt = dm.exportLinksText();
            if (txt == null || txt.trim().isEmpty()) {
                host.onShowToast("No links to export");
            } else {
                copyToClipboard(act, host, txt, "Download Links");
            }
        });
        toolRow.addView(exportBtn, new LinearLayout.LayoutParams(tp));

        TextView clearBtn = UiDrawables.makeChip(act, "Clear Done", pal.surfaceElevated, pal.danger, pal.border);
        clearBtn.setOnClickListener(v -> {
            dm.clearCompleted();
            ref[0].dismiss();
            showDownloadsSheetFiltered(act, host, filter);
        });
        toolRow.addView(clearBtn);

        toolScroll.addView(toolRow);
        LinearLayout.LayoutParams tsp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tsp.bottomMargin = UiDrawables.dp(act, 12);
        col.addView(toolScroll, tsp);

        // Transfer List Container (live-updated while dialog is open!)
        LinearLayout listBox = makeColumn(act);
        col.addView(listBox);

        Runnable renderList = () -> {
            listBox.removeAllViews();
            List<DownloadManagerEngine.TransferItem> all = dm.getTransfers();
            List<DownloadManagerEngine.TransferItem> filtered = new ArrayList<>();
            for (DownloadManagerEngine.TransferItem it : all) {
                if ("all".equals(filter)) {
                    filtered.add(it);
                } else if ("active".equals(filter)) {
                    if (DownloadManagerEngine.STATUS_RUNNING.equals(it.status)
                            || DownloadManagerEngine.STATUS_PAUSED.equals(it.status)
                            || DownloadManagerEngine.STATUS_SCHEDULED.equals(it.status)) filtered.add(it);
                } else if ("done".equals(filter)) {
                    if (DownloadManagerEngine.STATUS_DONE.equals(it.status)) filtered.add(it);
                } else {
                    String cat = DownloadManagerEngine.getCategory(it);
                    if (filter.equalsIgnoreCase(cat)) filtered.add(it);
                }
            }
            if (filtered.isEmpty()) {
                TextView empty = UiDrawables.makeLabel(act,
                        "No downloads in this tab yet. Tap + Add URL, Batch, or download from any site.",
                        13f, pal.textSecondary, false);
                empty.setPadding(0, UiDrawables.dp(act, 16), 0, UiDrawables.dp(act, 16));
                listBox.addView(empty);
            } else {
                for (DownloadManagerEngine.TransferItem item : filtered) {
                    listBox.addView(buildTransferCard(act, host, pal, prefs, dm, item, ref, filter));
                }
            }
        };
        renderList.run();

        ref[0] = createSheet(act, pal, col);

        // Live refresh while sheet is visible & transfers are running
        final Runnable[] ticker = new Runnable[1];
        ticker[0] = () -> {
            if (ref[0] != null && ref[0].isShowing()) {
                if (!dm.getActiveTransfers().isEmpty()) {
                    renderList.run();
                }
                UI.postDelayed(ticker[0], 850);
            }
        };
        UI.postDelayed(ticker[0], 850);
        ref[0].setOnDismissListener(d -> UI.removeCallbacks(ticker[0]));
        ref[0].show();
    }

    private static View buildTransferCard(Activity act, Host host, Prefs.Palette pal, Prefs prefs,
                                          DownloadManagerEngine dm, DownloadManagerEngine.TransferItem item,
                                          Dialog[] sheetRef, String filter) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        int pad = UiDrawables.dp(act, 12);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(UiDrawables.roundRect(pal.surfaceElevated, UiDrawables.dp(act, 14), UiDrawables.dp(act, 1), pal.border));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiDrawables.dp(act, 10);
        card.setLayoutParams(lp);

        TextView nameTv = UiDrawables.makeLabel(act, item.fileName == null ? "download" : item.fileName, 14f, pal.textPrimary, true);
        nameTv.setMaxLines(1);
        nameTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        card.addView(nameTv);

        String meta = DownloadManagerEngine.formatBytes(item.downloadedBytes);
        if (item.totalBytes > 0) meta += " / " + DownloadManagerEngine.formatBytes(item.totalBytes);
        if (DownloadManagerEngine.STATUS_RUNNING.equals(item.status)) {
            if (item.speedBps > 0) meta += "  •  " + DownloadManagerEngine.formatSpeed(item.speedBps);
            meta += "  •  " + item.progressPercent() + "%";
        } else if (DownloadManagerEngine.STATUS_FAILED.equals(item.status) && item.errorMsg != null) {
            meta += "  •  " + item.errorMsg;
        } else {
            meta += "  •  " + item.status.toUpperCase(Locale.US);
        }
        TextView metaTv = UiDrawables.makeLabel(act, meta, 11.5f,
                DownloadManagerEngine.STATUS_FAILED.equals(item.status) ? pal.danger : pal.textSecondary, false);
        card.addView(metaTv);

        SquigglyProgressView sq = new SquigglyProgressView(act, true);
        sq.setProgress(item.progressPercent());
        if (DownloadManagerEngine.STATUS_FAILED.equals(item.status)) {
            sq.setState(SquigglyProgressView.STATE_ERROR);
        } else if (DownloadManagerEngine.STATUS_DONE.equals(item.status)) {
            sq.setState(SquigglyProgressView.STATE_COMPLETE);
        } else if (DownloadManagerEngine.STATUS_PAUSED.equals(item.status) || DownloadManagerEngine.STATUS_SCHEDULED.equals(item.status)) {
            sq.setState(SquigglyProgressView.STATE_PAUSED);
        } else {
            sq.setState(SquigglyProgressView.STATE_ACTIVE);
        }
        LinearLayout.LayoutParams sqp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiDrawables.dp(act, 14));
        sqp.topMargin = UiDrawables.dp(act, 6);
        sqp.bottomMargin = UiDrawables.dp(act, 8);
        card.addView(sq, sqp);

        LinearLayout actions = new LinearLayout(act);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.rightMargin = UiDrawables.dp(act, 6);

        boolean running = DownloadManagerEngine.STATUS_RUNNING.equals(item.status);
        boolean done = DownloadManagerEngine.STATUS_DONE.equals(item.status);
        if (done) {
            TextView openBtn = UiDrawables.makeChip(act, "Open", pal.accentSoft, pal.accent, pal.border);
            openBtn.setOnClickListener(v -> openDownloadedItem(act, host, item));
            actions.addView(openBtn, new LinearLayout.LayoutParams(p));
        } else {
            TextView prBtn = UiDrawables.makeChip(act, running ? "Pause" : "Resume", pal.surface, pal.accent, pal.border);
            prBtn.setOnClickListener(v -> {
                if (running) dm.pause(item.id);
                else dm.resumeOrRetry(prefs, item.id);
                sheetRef[0].dismiss();
                showDownloadsSheetFiltered(act, host, filter);
            });
            actions.addView(prBtn, new LinearLayout.LayoutParams(p));
        }

        TextView propBtn = UiDrawables.makeChip(act, "Properties", pal.surface, pal.textPrimary, pal.border);
        propBtn.setOnClickListener(v -> {
            sheetRef[0].dismiss();
            showDownloadPropertiesSheet(act, host, item);
        });
        actions.addView(propBtn, new LinearLayout.LayoutParams(p));

        TextView delBtn = UiDrawables.makeChip(act, "Delete", pal.surface, pal.danger, pal.border);
        delBtn.setOnClickListener(v -> {
            dm.delete(item.id);
            sheetRef[0].dismiss();
            showDownloadsSheetFiltered(act, host, filter);
        });
        actions.addView(delBtn);

        card.addView(actions);
        return card;
    }

    private static void openDownloadedItem(Activity act, Host host, DownloadManagerEngine.TransferItem item) {
        try {
            Uri uri = null;
            if (item.savedUri != null && !item.savedUri.isEmpty()) {
                uri = Uri.parse(item.savedUri);
            } else if (item.savedPath != null && !item.savedPath.isEmpty()) {
                File f = new File(item.savedPath);
                if (f.exists()) {
                    uri = FileProvider.getUriForFile(act, act.getPackageName() + ".fileprovider", f);
                }
            }
            if (uri == null) {
                host.onShowToast("File not found on storage");
                return;
            }
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, item.mimeType == null || item.mimeType.isEmpty() ? "*/*" : item.mimeType);
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(Intent.createChooser(view, "Open with"));
        } catch (Exception e) {
            host.onShowToast("No app found to open this file");
        }
    }

    private static void showBatchPatternDialog(Activity act, Host host) {
        Prefs prefs = host.getPrefs();
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];
        col.addView(makeHeader(act, pal, "Batch / Pattern Downloader",
                "Use [01-10] or [1-20] in any URL", () -> ref[0].dismiss()));

        EditText patEt = makeInput(act, pal, "https://example.com/file_[01-10].jpg", "");
        col.addView(patEt);

        TextView goBtn = UiDrawables.makePillButton(act, "Expand & Queue All", true, pal);
        goBtn.setOnClickListener(v -> {
            String raw = patEt.getText().toString().trim();
            List<String> urls = DownloadManagerEngine.expandPatternUrls(raw);
            int queued = 0;
            for (String u : urls) {
                if (PrivacySecurityHelper.isSafePublicUrlSyntax(u) && !PrivacySecurityHelper.isDrmProtectedUrl(u, null)) {
                    host.getDownloader().enqueue(prefs, u, "", "", null);
                    queued++;
                }
            }
            ref[0].dismiss();
            host.onShowToast(queued > 0 ? ("Queued " + queued + " batch downloads") : "No valid public URLs found");
        });
        col.addView(goBtn);

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    private static void showImportLinksDialog(Activity act, Host host) {
        Prefs prefs = host.getPrefs();
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];
        col.addView(makeHeader(act, pal, "Import Multiple Links",
                "Paste text containing http(s) links", () -> ref[0].dismiss()));

        EditText et = makeInput(act, pal, "Paste links here...", readClipboard(act));
        et.setSingleLine(false);
        et.setMinLines(4);
        et.setMaxLines(8);
        col.addView(et);

        TextView goBtn = UiDrawables.makePillButton(act, "Import & Start All", true, pal);
        goBtn.setOnClickListener(v -> {
            List<String> urls = DownloadManagerEngine.parseLinksFromText(et.getText().toString());
            int queued = 0;
            for (String u : urls) {
                if (PrivacySecurityHelper.isSafePublicUrlSyntax(u) && !PrivacySecurityHelper.isDrmProtectedUrl(u, null)) {
                    host.getDownloader().enqueue(prefs, u, "", "", null);
                    queued++;
                }
            }
            ref[0].dismiss();
            host.onShowToast(queued > 0 ? ("Queued " + queued + " links") : "No valid links found");
        });
        col.addView(goBtn);

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    private static void showRssGrabberDialog(Activity act, Host host) {
        Prefs prefs = host.getPrefs();
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];
        col.addView(makeHeader(act, pal, "RSS Media Grabber",
                "Fetch downloadable enclosures from an RSS/Atom feed", () -> ref[0].dismiss()));

        EditText feedEt = makeInput(act, pal, "https://example.com/feed.xml", "");
        col.addView(feedEt);

        TextView fetchBtn = UiDrawables.makePillButton(act, "Fetch & Queue Media", true, pal);
        fetchBtn.setOnClickListener(v -> {
            String fUrl = feedEt.getText().toString().trim();
            if (!PrivacySecurityHelper.isSafePublicUrlSyntax(fUrl)) {
                host.onShowToast("Enter a valid public https:// feed URL");
                return;
            }
            host.onShowToast("Fetching RSS feed...");
            host.getDownloader().fetchRssLinks(fUrl, (urls, err) -> {
                if (err != null) {
                    host.onShowToast("RSS error: " + err);
                    return;
                }
                int q = 0;
                for (String u : urls) {
                    if (PrivacySecurityHelper.isSafePublicUrlSyntax(u)) {
                        host.getDownloader().enqueue(prefs, u, "", "", null);
                        q++;
                    }
                }
                host.onShowToast(q > 0 ? ("Queued " + q + " RSS items") : "No media links found in feed");
            });
            ref[0].dismiss();
        });
        col.addView(fetchBtn);

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    private static void showDownloadPropertiesSheet(Activity act, Host host, DownloadManagerEngine.TransferItem item) {
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];
        col.addView(makeHeader(act, pal, "Download Properties", item.fileName, () -> ref[0].dismiss()));

        col.addView(UiDrawables.makeLabel(act, "Status: " + item.status + " (" + item.progressPercent() + "%)", 13f, pal.textPrimary, true));
        col.addView(UiDrawables.makeLabel(act, "Size: " + DownloadManagerEngine.formatBytes(item.downloadedBytes)
                + (item.totalBytes > 0 ? " / " + DownloadManagerEngine.formatBytes(item.totalBytes) : ""), 12f, pal.textSecondary, false));
        col.addView(UiDrawables.makeLabel(act, "Parts: " + item.threads + "  •  Path: " + (item.savedPath == null ? "Pending" : item.savedPath), 12f, pal.textSecondary, false));

        col.addView(UiDrawables.makeDivider(act, pal, 8));
        TextView md5Tv = UiDrawables.makeLabel(act, "MD5: Tap Verify Checksums", 11.5f, pal.textSecondary, false);
        TextView shaTv = UiDrawables.makeLabel(act, "SHA-256: Tap Verify Checksums", 11.5f, pal.textSecondary, false);
        col.addView(md5Tv);
        col.addView(shaTv);

        LinearLayout hashRow = new LinearLayout(act);
        hashRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = UiDrawables.dp(act, 8);
        hlp.bottomMargin = UiDrawables.dp(act, 10);
        hashRow.setLayoutParams(hlp);

        TextView hashBtn = UiDrawables.makePillButton(act, "Verify Checksums", false, pal);
        hashBtn.setOnClickListener(v -> {
            if (item.savedPath == null || item.savedPath.isEmpty()) {
                host.onShowToast("File not saved to disk yet");
                return;
            }
            md5Tv.setText("MD5: Calculating...");
            shaTv.setText("SHA-256: Calculating...");
            SHEET_BG.execute(() -> {
                File f = new File(item.savedPath);
                String md5 = PrivacySecurityHelper.computeChecksum(f, "MD5");
                String sha = PrivacySecurityHelper.computeChecksum(f, "SHA-256");
                act.runOnUiThread(() -> {
                    md5Tv.setText("MD5: " + (md5.isEmpty() ? "Unavailable" : md5));
                    shaTv.setText("SHA-256: " + (sha.isEmpty() ? "Unavailable" : sha));
                });
            });
        });

        TextView subBtn = UiDrawables.makePillButton(act, "Find Subtitles", false, pal);
        subBtn.setOnClickListener(v -> {
            ref[0].dismiss();
            host.onOpenUrl(DownloadManagerEngine.buildSubtitleSearchUrl(item.fileName), true, false);
        });

        LinearLayout.LayoutParams hp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hp1.rightMargin = UiDrawables.dp(act, 6);
        hashRow.addView(hashBtn, hp1);
        hashRow.addView(subBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(hashRow);

        // Refresh expired download link
        col.addView(UiDrawables.makeLabel(act, "Refresh Expired Link", 13f, pal.textPrimary, true));
        EditText newUrlEt = makeInput(act, pal, "New download URL", item.url);
        EditText newRefEt = makeInput(act, pal, "Referer (optional)", item.referer);
        col.addView(newUrlEt);
        col.addView(newRefEt);

        TextView refreshBtn = UiDrawables.makePillButton(act, "Refresh & Resume", true, pal);
        refreshBtn.setOnClickListener(v -> {
            String nu = newUrlEt.getText().toString().trim();
            String nr = newRefEt.getText().toString().trim();
            if (!PrivacySecurityHelper.isSafePublicUrlSyntax(nu)) {
                host.onShowToast("Enter a valid public URL");
                return;
            }
            host.getDownloader().refreshDownloadUrl(host.getPrefs(), item.id, nu, nr);
            ref[0].dismiss();
            host.onShowToast("Link refreshed & resumed");
        });
        col.addView(refreshBtn);

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    // -------------------------------------------------------------------------
    // 4. Confirm Download Dialog (UI-Thread-Safe Syntax Check + Referer + Parts + Delay)
    // -------------------------------------------------------------------------

    public static void showDownloadConfirmDialog(Activity act, Host host, String url, String suggestedName,
                                                 String mime, String userAgent, String referer) {
        if (url != null && PrivacySecurityHelper.isDrmProtectedUrl(url, mime)) {
            host.onShowToast(PrivacySecurityHelper.DRM_BLOCK_MESSAGE);
            return;
        }
        Prefs prefs = host.getPrefs();
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        col.addView(makeHeader(act, pal, "Start Download", "Verify filename, referer & parts", () -> ref[0].dismiss()));

        EditText urlEt = makeInput(act, pal, "https://...", url);
        String defaultName = (suggestedName == null || suggestedName.trim().isEmpty())
                ? DownloadManagerEngine.guessNameFromUrl(url, mime) : suggestedName;
        EditText nameEt = makeInput(act, pal, "File name", defaultName);
        EditText refEt = makeInput(act, pal, "Referer (optional)", referer);
        EditText partsEt = makeInput(act, pal, "Parts (1-32)", String.valueOf(prefs.getDownloadThreads()));

        col.addView(UiDrawables.makeLabel(act, "URL", 11.5f, pal.textSecondary, false));
        col.addView(urlEt);
        col.addView(UiDrawables.makeLabel(act, "File Name", 11.5f, pal.textSecondary, false));
        col.addView(nameEt);
        col.addView(UiDrawables.makeLabel(act, "Referer", 11.5f, pal.textSecondary, false));
        col.addView(refEt);
        col.addView(UiDrawables.makeLabel(act, "Parallel Parts (1-32)", 11.5f, pal.textSecondary, false));
        col.addView(partsEt);

        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView laterBtn = UiDrawables.makePillButton(act, "Paused", false, pal);
        TextView delayBtn = UiDrawables.makePillButton(act, "Delay 5m", false, pal);
        TextView startBtn = UiDrawables.makePillButton(act, "Download", true, pal);

        java.util.function.Consumer<Integer> trigger = mode -> {
            String u = urlEt.getText().toString().trim();
            if (u.isEmpty()) {
                host.onShowToast("Enter a download URL");
                return;
            }
            if (PrivacySecurityHelper.isDrmProtectedUrl(u, mime)) {
                host.onShowToast(PrivacySecurityHelper.DRM_BLOCK_MESSAGE);
                return;
            }
            if (!PrivacySecurityHelper.isSafePublicUrlSyntax(u)) {
                host.onShowToast("Blocked unsafe or private network URL");
                return;
            }
            int parts = prefs.getDownloadThreads();
            try {
                parts = Math.max(1, Math.min(32, Integer.parseInt(partsEt.getText().toString().trim())));
            } catch (Exception ignored) { }
            String fname = nameEt.getText().toString().trim();
            if (mode == 2) {
                host.getDownloader().enqueueDelayed(prefs, u, fname, mime, userAgent, 5 * 60 * 1000L);
                ref[0].dismiss();
                host.onShowToast("Scheduled download in 5 minutes");
            } else {
                boolean startPaused = (mode == 1);
                host.getDownloader().enqueueWithOptions(
                        prefs, u, fname, mime, userAgent,
                        refEt.getText().toString().trim(), parts, startPaused);
                ref[0].dismiss();
                host.onShowToast(startPaused ? "Added paused" : "Download started");
            }
        };

        laterBtn.setOnClickListener(v -> trigger.accept(1));
        delayBtn.setOnClickListener(v -> trigger.accept(2));
        startBtn.setOnClickListener(v -> trigger.accept(0));

        LinearLayout.LayoutParams bp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bp1.rightMargin = UiDrawables.dp(act, 6);
        btns.addView(laterBtn, bp1);
        btns.addView(delayBtn, new LinearLayout.LayoutParams(bp1));
        btns.addView(startBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
        col.addView(btns);

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    // -------------------------------------------------------------------------
    // 5. Media Sniffer + yt-dlp Sheet
    // -------------------------------------------------------------------------

    public static void showMediaPreviewSheet(Activity act, Host host, String initialType) {
        Prefs.Palette pal = host.getPalette();
        MediaSniffer sniffer = host.getMediaSniffer();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        String currentUrl = host.getCurrentUrl();
        col.addView(makeHeader(act, pal, "Detected Media",
                sniffer.getTotalCount() + " items on this page", () -> ref[0].dismiss()));

        // Type Tabs: Video | Audio | Images
        LinearLayout tabRow = new LinearLayout(act);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trp.bottomMargin = UiDrawables.dp(act, 10);
        tabRow.setLayoutParams(trp);

        String[][] mTabs = {
                {MediaSniffer.TYPE_VIDEO, "Videos (" + sniffer.getVideos().size() + ")"},
                {MediaSniffer.TYPE_AUDIO, "Audio (" + sniffer.getAudios().size() + ")"},
                {MediaSniffer.TYPE_IMAGE, "Images (" + sniffer.getImages().size() + ")"}
        };
        for (int i = 0; i < mTabs.length; i++) {
            String tKey = mTabs[i][0];
            boolean sel = tKey.equals(initialType);
            TextView chip = UiDrawables.makeChip(act, mTabs[i][1],
                    sel ? pal.accentSoft : pal.surfaceElevated,
                    sel ? pal.accent : pal.textSecondary,
                    sel ? pal.accent : pal.border);
            chip.setOnClickListener(v -> {
                ref[0].dismiss();
                showMediaPreviewSheet(act, host, tKey);
            });
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < mTabs.length - 1) tp.rightMargin = UiDrawables.dp(act, 6);
            tabRow.addView(chip, tp);
        }
        col.addView(tabRow);

        // yt-dlp quick extractor for current webpage
        if (currentUrl != null && currentUrl.startsWith("http")) {
            LinearLayout ytRow = new LinearLayout(act);
            ytRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams ylp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ylp.bottomMargin = UiDrawables.dp(act, 12);
            ytRow.setLayoutParams(ylp);

            TextView mp4Btn = UiDrawables.makePillButton(act, "Save Video (MP4)", true, pal);
            mp4Btn.setOnClickListener(v -> {
                if (PrivacySecurityHelper.isDrmProtectedUrl(currentUrl, null)) {
                    host.onShowToast(PrivacySecurityHelper.DRM_BLOCK_MESSAGE);
                    return;
                }
                ref[0].dismiss();
                host.onShowToast("Extracting video via yt-dlp...");
                YtDlpEngine.downloadAsync(act.getApplicationContext(), currentUrl, false, "1080", "mp3", true,
                        (ok, message) -> act.runOnUiThread(() -> host.onShowToast(message)));
            });

            TextView mp3Btn = UiDrawables.makePillButton(act, "Save Audio (MP3)", false, pal);
            mp3Btn.setOnClickListener(v -> {
                if (PrivacySecurityHelper.isDrmProtectedUrl(currentUrl, null)) {
                    host.onShowToast(PrivacySecurityHelper.DRM_BLOCK_MESSAGE);
                    return;
                }
                ref[0].dismiss();
                host.onShowToast("Extracting MP3 audio...");
                YtDlpEngine.downloadAsync(act.getApplicationContext(), currentUrl, true, "1080", "mp3", true,
                        (ok, message) -> act.runOnUiThread(() -> host.onShowToast(message)));
            });

            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            p1.rightMargin = UiDrawables.dp(act, 8);
            ytRow.addView(mp4Btn, p1);
            ytRow.addView(mp3Btn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            col.addView(ytRow);
        }

        List<MediaSniffer.MediaItem> list = new ArrayList<>();
        if (MediaSniffer.TYPE_AUDIO.equals(initialType)) {
            list.addAll(sniffer.getAudios());
        } else if (MediaSniffer.TYPE_IMAGE.equals(initialType)) {
            list.addAll(sniffer.getImages());
        } else {
            list.addAll(sniffer.getVideos());
        }

        if (list.isEmpty()) {
            col.addView(UiDrawables.makeLabel(act, "No direct media streams in this tab yet. Play a video or use Save Video above.",
                    13f, pal.textSecondary, false));
        } else {
            for (MediaSniffer.MediaItem item : list) {
                LinearLayout card = new LinearLayout(act);
                card.setOrientation(LinearLayout.VERTICAL);
                int pad = UiDrawables.dp(act, 12);
                card.setPadding(pad, pad, pad, pad);
                card.setBackground(UiDrawables.roundRect(pal.surfaceElevated, UiDrawables.dp(act, 14), UiDrawables.dp(act, 1), pal.border));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = UiDrawables.dp(act, 8);
                card.setLayoutParams(lp);

                String title = (item.title == null || item.title.isEmpty()) ? item.type.toUpperCase(Locale.US) : item.title;
                card.addView(UiDrawables.makeLabel(act, title + " (" + item.ext + ")", 13.5f, pal.textPrimary, true));
                TextView urlTv = UiDrawables.makeLabel(act, item.url, 11f, pal.textSecondary, false);
                urlTv.setMaxLines(1);
                urlTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                card.addView(urlTv);

                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rp.topMargin = UiDrawables.dp(act, 8);
                row.setLayoutParams(rp);

                TextView dlBtn = UiDrawables.makeChip(act, "Download", pal.accentSoft, pal.accent, pal.border);
                dlBtn.setOnClickListener(v -> {
                    ref[0].dismiss();
                    showDownloadConfirmDialog(act, host, item.url, title + "." + item.ext, "", null, item.referer);
                });
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cp.rightMargin = UiDrawables.dp(act, 6);
                row.addView(dlBtn, cp);

                if (MediaSniffer.TYPE_VIDEO.equals(item.type) || MediaSniffer.TYPE_AUDIO.equals(item.type)) {
                    TextView playBtn = UiDrawables.makeChip(act, "Play", pal.surface, pal.textPrimary, pal.border);
                    playBtn.setOnClickListener(v -> {
                        ref[0].dismiss();
                        host.onOpenPlayer(item.url, title, item.referer, item.cookie);
                    });
                    row.addView(playBtn, new LinearLayout.LayoutParams(cp));
                }

                TextView copyBtn = UiDrawables.makeChip(act, "Copy", pal.surface, pal.textSecondary, pal.border);
                copyBtn.setOnClickListener(v -> copyToClipboard(act, host, item.url, "Media URL"));
                row.addView(copyBtn);

                card.addView(row);
                col.addView(card);
            }
        }

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    // -------------------------------------------------------------------------
    // 6. Tabs Sheet
    // -------------------------------------------------------------------------

    public static void showTabsSheet(Activity act, Host host) {
        Prefs.Palette pal = host.getPalette();
        TabManager tm = host.getTabManager();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        col.addView(makeHeader(act, pal, "Tabs (" + tm.getCount() + ")",
                "Tap to switch  •  Burn clears all", () -> ref[0].dismiss()));

        LinearLayout topBar = new LinearLayout(act);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbp.bottomMargin = UiDrawables.dp(act, 12);
        topBar.setLayoutParams(tbp);

        TextView newBtn = UiDrawables.makePillButton(act, "+ New Tab", true, pal);
        newBtn.setOnClickListener(v -> { ref[0].dismiss(); host.onOpenUrl("", true, false); });
        TextView privBtn = UiDrawables.makePillButton(act, "Private", false, pal);
        privBtn.setOnClickListener(v -> { ref[0].dismiss(); host.onOpenUrl("", true, true); });
        TextView burnBtn = UiDrawables.makePillButton(act, "Burn All", false, pal);
        burnBtn.setTextColor(pal.danger);
        burnBtn.setOnClickListener(v -> { ref[0].dismiss(); host.onBurnAllTabs(); });

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bp.rightMargin = UiDrawables.dp(act, 6);
        topBar.addView(newBtn, bp);
        topBar.addView(privBtn, new LinearLayout.LayoutParams(bp));
        topBar.addView(burnBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(topBar);

        List<TabManager.BrowserTab> tabs = tm.getTabs();
        int activeIdx = tm.getActiveIndex();
        for (int i = 0; i < tabs.size(); i++) {
            final int idx = i;
            TabManager.BrowserTab t = tabs.get(i);
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pad = UiDrawables.dp(act, 12);
            row.setPadding(pad, UiDrawables.dp(act, 10), pad, UiDrawables.dp(act, 10));
            int strokeCol = (idx == activeIdx) ? (t.isBurn ? pal.burnAccent : pal.accent) : pal.border;
            row.setBackground(UiDrawables.rippleRound(act, pal.surfaceElevated, 14f, strokeCol, pal.isLight));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.bottomMargin = UiDrawables.dp(act, 8);
            row.setLayoutParams(rp);

            LinearLayout info = new LinearLayout(act);
            info.setOrientation(LinearLayout.VERTICAL);
            String title = (t.isBurn ? "[Private] " : "") + (t.title == null || t.title.isEmpty() ? "New Tab" : t.title);
            TextView tv = UiDrawables.makeLabel(act, title, 14f, pal.textPrimary, idx == activeIdx);
            tv.setMaxLines(1);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(tv);
            TextView uv = UiDrawables.makeLabel(act, t.isHome() ? "Home" : t.url, 11.5f, pal.textSecondary, false);
            uv.setMaxLines(1);
            uv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            info.addView(uv);
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            ImageView closeBtn = UiDrawables.makeIconBtn(act, R.drawable.ic_close, pal.textSecondary, 32, 6, "Close tab");
            closeBtn.setOnClickListener(v -> {
                host.onCloseTab(idx);
                ref[0].dismiss();
                showTabsSheet(act, host);
            });
            row.addView(closeBtn);
            row.setOnClickListener(v -> {
                ref[0].dismiss();
                host.onSwitchTab(idx);
            });
            col.addView(row);
        }

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    // -------------------------------------------------------------------------
    // 7. Bookmarks Sheet
    // -------------------------------------------------------------------------

    public static void showBookmarksSheet(Activity act, Host host) {
        Prefs.Palette pal = host.getPalette();
        BrowserStore store = host.getStore();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        col.addView(makeHeader(act, pal, "Bookmarks", "Saved pages", () -> ref[0].dismiss()));

        String curUrl = host.getCurrentUrl();
        if (curUrl != null && curUrl.startsWith("http")) {
            boolean saved = store.isBookmarked(curUrl);
            TextView toggleBtn = UiDrawables.makePillButton(act,
                    saved ? "Remove Current Page" : "+ Bookmark Current Page", !saved, pal);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = UiDrawables.dp(act, 12);
            toggleBtn.setOnClickListener(v -> {
                boolean now = store.toggleBookmark(host.getCurrentTitle(), curUrl);
                host.onShowToast(now ? "Bookmarked" : "Removed bookmark");
                ref[0].dismiss();
                showBookmarksSheet(act, host);
            });
            col.addView(toggleBtn, lp);
        }

        List<BrowserStore.Entry> list = store.getBookmarks();
        if (list.isEmpty()) {
            col.addView(UiDrawables.makeLabel(act, "No bookmarks saved yet.", 13f, pal.textSecondary, false));
        } else {
            for (BrowserStore.Entry e : list) {
                col.addView(makeActionRow(act, pal, e.title, e.url, () -> {
                    ref[0].dismiss();
                    host.onOpenUrl(e.url, false, false);
                }));
            }
        }

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    // -------------------------------------------------------------------------
    // 8. History Sheet
    // -------------------------------------------------------------------------

    public static void showHistorySheet(Activity act, Host host) {
        Prefs.Palette pal = host.getPalette();
        BrowserStore store = host.getStore();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        col.addView(makeHeader(act, pal, "History", "Recent visits", () -> ref[0].dismiss()));

        TextView clearBtn = UiDrawables.makePillButton(act, "Clear History", false, pal);
        clearBtn.setTextColor(pal.danger);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = UiDrawables.dp(act, 12);
        clearBtn.setOnClickListener(v -> {
            store.clearHistory();
            host.onShowToast("History cleared");
            ref[0].dismiss();
        });
        col.addView(clearBtn, lp);

        List<BrowserStore.Entry> list = store.getHistory();
        if (list.isEmpty()) {
            col.addView(UiDrawables.makeLabel(act, "Browsing history is empty.", 13f, pal.textSecondary, false));
        } else {
            int max = Math.min(list.size(), 50);
            for (int i = 0; i < max; i++) {
                BrowserStore.Entry e = list.get(i);
                col.addView(makeActionRow(act, pal, e.title, e.url, () -> {
                    ref[0].dismiss();
                    host.onOpenUrl(e.url, false, false);
                }));
            }
        }

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    // -------------------------------------------------------------------------
    // 9. Offline Pages Sheet
    // -------------------------------------------------------------------------

    public static void showOfflinePagesSheet(Activity act, Host host) {
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        col.addView(makeHeader(act, pal, "Saved Offline Pages", "Stored MHT archives", () -> ref[0].dismiss()));

        File dir = new File(act.getFilesDir(), "offline_pages");
        File[] files = dir.exists() ? dir.listFiles() : null;
        if (files == null || files.length == 0) {
            col.addView(UiDrawables.makeLabel(act, "No offline pages saved yet.", 13f, pal.textSecondary, false));
        } else {
            for (File f : files) {
                if (!f.isFile()) continue;
                col.addView(makeActionRow(act, pal, f.getName(),
                        DownloadManagerEngine.formatBytes(f.length()), () -> {
                            ref[0].dismiss();
                            host.onOpenOfflineFile(f);
                        }));
            }
        }

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    // -------------------------------------------------------------------------
    // 10. Long-Press Context Menu
    // -------------------------------------------------------------------------

    public static void showLongPressMenu(Activity act, Host host, String linkUrl, String imageUrl) {
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        String display = (linkUrl != null && !linkUrl.isEmpty()) ? linkUrl : (imageUrl == null ? "" : imageUrl);
        col.addView(makeHeader(act, pal, "Link & Media Actions", display, () -> ref[0].dismiss()));

        if (linkUrl != null && !linkUrl.isEmpty()) {
            col.addView(makeActionRow(act, pal, "Open in New Tab", linkUrl, () -> {
                ref[0].dismiss();
                host.onOpenUrl(linkUrl, true, false);
            }));
            col.addView(makeActionRow(act, pal, "Open in Private Tab", "Isolated session", () -> {
                ref[0].dismiss();
                host.onOpenUrl(linkUrl, true, true);
            }));
            col.addView(makeActionRow(act, pal, "Download Link", "Add to BrowseZ Downloader", () -> {
                ref[0].dismiss();
                showDownloadConfirmDialog(act, host, linkUrl, "", "", null, host.getCurrentUrl());
            }));
            col.addView(makeActionRow(act, pal, "Copy Link Address", null, () -> {
                ref[0].dismiss();
                copyToClipboard(act, host, linkUrl, "Link");
            }));
            col.addView(makeActionRow(act, pal, "Share Link", null, () -> {
                ref[0].dismiss();
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("text/plain");
                share.putExtra(Intent.EXTRA_TEXT, linkUrl);
                try { act.startActivity(Intent.createChooser(share, "Share link")); } catch (Exception ignored) { }
            }));
        }

        if (imageUrl != null && !imageUrl.isEmpty()) {
            col.addView(makeActionRow(act, pal, "Download Image", imageUrl, () -> {
                ref[0].dismiss();
                showDownloadConfirmDialog(act, host, imageUrl, "", "image/jpeg", null, host.getCurrentUrl());
            }));
            col.addView(makeActionRow(act, pal, "Copy Image URL", null, () -> {
                ref[0].dismiss();
                copyToClipboard(act, host, imageUrl, "Image URL");
            }));
        }

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    // -------------------------------------------------------------------------
    // 11. Complete Settings Sheet
    // -------------------------------------------------------------------------

    public static void showSettingsSheet(Activity act, Host host) {
        Prefs prefs = host.getPrefs();
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        col.addView(makeHeader(act, pal, "Settings", "BrowseZ v3.3.4", () -> ref[0].dismiss()));

        // APPEARANCE
        col.addView(UiDrawables.makeLabel(act, "APPEARANCE", 11f, pal.accent, true));
        col.addView(makeActionRow(act, pal, "Theme: " + prefs.getTheme().toUpperCase(Locale.US),
                "Tap to cycle OLED / Liquid Glass / Dim / Light", () -> {
                    String cur = prefs.getTheme();
                    int idx = 0;
                    for (int i = 0; i < Prefs.THEMES.length; i++) {
                        if (Prefs.THEMES[i].equals(cur)) { idx = (i + 1) % Prefs.THEMES.length; break; }
                    }
                    prefs.setTheme(Prefs.THEMES[idx]);
                    ref[0].dismiss();
                    host.onThemeChanged();
                    showSettingsSheet(act, host);
                }));
        col.addView(makeActionRow(act, pal, "Accent Color: " + prefs.getAccent().toUpperCase(Locale.US),
                "Tap to cycle Cyan / Indigo / Emerald / Amber / Rose", () -> {
                    String cur = prefs.getAccent();
                    int idx = 0;
                    for (int i = 0; i < Prefs.ACCENTS.length; i++) {
                        if (Prefs.ACCENTS[i].equals(cur)) { idx = (i + 1) % Prefs.ACCENTS.length; break; }
                    }
                    prefs.setAccent(Prefs.ACCENTS[idx]);
                    ref[0].dismiss();
                    host.onThemeChanged();
                    showSettingsSheet(act, host);
                }));
        col.addView(makeActionRow(act, pal, "Animation Speed: " + prefs.getAnimSpeed().toUpperCase(Locale.US),
                "Smooth / Fast / Off", () -> {
                    String cur = prefs.getAnimSpeed();
                    int idx = 0;
                    for (int i = 0; i < Prefs.ANIM_IDS.length; i++) {
                        if (Prefs.ANIM_IDS[i].equals(cur)) { idx = (i + 1) % Prefs.ANIM_IDS.length; break; }
                    }
                    prefs.setAnimSpeed(Prefs.ANIM_IDS[idx]);
                    ref[0].dismiss();
                    showSettingsSheet(act, host);
                }));
        col.addView(makeActionRow(act, pal, "Text Zoom: " + prefs.getTextZoom() + "%",
                "Tap to cycle 85% / 100% / 115% / 130% / 150%", () -> {
                    int[] steps = {85, 100, 115, 130, 150};
                    int cur = prefs.getTextZoom();
                    int next = steps[0];
                    for (int i = 0; i < steps.length; i++) {
                        if (cur <= steps[i]) { next = steps[(i + 1) % steps.length]; break; }
                    }
                    prefs.setTextZoom(next);
                    ref[0].dismiss();
                    host.onRefreshPage();
                    showSettingsSheet(act, host);
                }));
        col.addView(makeToggleRow(act, pal, "Edge Swipe Gestures", "Swipe screen edges to go Back / Forward",
                prefs.isEdgeGestures(), prefs::setEdgeGestures));
        col.addView(makeToggleRow(act, pal, "Volume Key Scroll", "Scroll pages with volume buttons",
                prefs.isVolumeScroll(), prefs::setVolumeScroll));

        // BROWSING & TABS
        col.addView(UiDrawables.makeLabel(act, "BROWSING & TABS", 11f, pal.accent, true));
        col.addView(makeActionRow(act, pal, "Search Engine: " + Prefs.searchLabel(prefs.getSearchEngine()),
                "Tap to switch Google / DuckDuckGo / Brave / Bing / YouTube / Wikipedia", () -> {
                    String cur = prefs.getSearchEngine();
                    int idx = 0;
                    for (int i = 0; i < Prefs.SEARCH_IDS.length; i++) {
                        if (Prefs.SEARCH_IDS[i].equals(cur)) { idx = (i + 1) % Prefs.SEARCH_IDS.length; break; }
                    }
                    prefs.setSearchEngine(Prefs.SEARCH_IDS[idx]);
                    ref[0].dismiss();
                    showSettingsSheet(act, host);
                }));
        col.addView(makeToggleRow(act, pal, "Desktop Site Default", "Request desktop layout on new tabs",
                prefs.isDesktopDefault(), prefs::setDesktopDefault));
        col.addView(makeToggleRow(act, pal, "Auto-Sleep Background Tabs", "Saves RAM & battery automatically",
                prefs.isAutoSleepTabs(), prefs::setAutoSleepTabs));
        col.addView(makeToggleRow(act, pal, "Background Media Play", "Keep audio playing when switching apps",
                prefs.isBackgroundPlay(), prefs::setBackgroundPlay));

        // DOWNLOADER ENGINE
        col.addView(UiDrawables.makeLabel(act, "DOWNLOAD MANAGER & VIDEO ENGINE", 11f, pal.accent, true));
        col.addView(makeActionRow(act, pal, "Parallel Parts: " + prefs.getDownloadThreads() + " threads",
                "Tap to cycle 1 / 4 / 8 / 16 / 32 chunks", () -> {
                    int[] th = {1, 4, 8, 16, 32};
                    int cur = prefs.getDownloadThreads();
                    int next = th[0];
                    for (int i = 0; i < th.length; i++) {
                        if (cur <= th[i]) { next = th[(i + 1) % th.length]; break; }
                    }
                    prefs.setDownloadThreads(next);
                    ref[0].dismiss();
                    showSettingsSheet(act, host);
                }));
        int spd = prefs.getSpeedLimitKbps();
        col.addView(makeActionRow(act, pal, "Speed Limit: " + (spd <= 0 ? "Unlimited" : (spd + " KB/s")),
                "Tap to cycle Unlimited / 512 KB/s / 1 MB/s / 2 MB/s / 5 MB/s", () -> {
                    int[] lims = {0, 512, 1024, 2048, 5120};
                    int next = lims[0];
                    for (int i = 0; i < lims.length; i++) {
                        if (spd == lims[i]) { next = lims[(i + 1) % lims.length]; break; }
                    }
                    prefs.setSpeedLimitKbps(next);
                    ref[0].dismiss();
                    showSettingsSheet(act, host);
                }));
        col.addView(makeActionRow(act, pal, "Download Folder: " + prefs.getCustomDownloadLabel(),
                "Tap to pick a custom SAF storage folder", () -> {
                    ref[0].dismiss();
                    host.onPickDownloadFolder();
                }));
        col.addView(makeToggleRow(act, pal, "Auto-Sort by Category", "Organize Video, Audio, Images & Docs into subfolders",
                prefs.isDownloadAutoSort(), prefs::setDownloadAutoSort));
        col.addView(makeToggleRow(act, pal, "Wi-Fi Only Downloads", "Pause active transfers on mobile data",
                prefs.isDownloadWifiOnly(), prefs::setDownloadWifiOnly));
        col.addView(makeToggleRow(act, pal, "Charging Only Downloads", "Only download while plugged in",
                prefs.isDownloadChargingOnly(), prefs::setDownloadChargingOnly));
        col.addView(makeToggleRow(act, pal, "Hidden Vault Folder", "Save downloads inside private .nomedia vault",
                prefs.isHiddenDownloadFolder(), prefs::setHiddenDownloadFolder));
        col.addView(makeToggleRow(act, pal, "Clipboard Link Auto-Grab", "Show quick download banner when copying URLs",
                prefs.isClipboardAutoGrab(), prefs::setClipboardAutoGrab));
        col.addView(makeActionRow(act, pal, "Update Video Sites Engine (yt-dlp)",
                "Refresh extractors for 1000+ video & audio sites", () -> {
                    host.onShowToast("Updating yt-dlp extractors...");
                    YtDlpEngine.updateAsync(act.getApplicationContext(),
                            (ok, message) -> act.runOnUiThread(() -> host.onShowToast(message)));
                }));

        // PRIVACY & SECURITY
        col.addView(UiDrawables.makeLabel(act, "PRIVACY, SECURITY & BACKUP", 11f, pal.accent, true));
        col.addView(makeToggleRow(act, pal, "Block 3rd-Party Cookies", "Restricts cross-site tracking",
                prefs.isBlock3pCookies(), prefs::setBlock3pCookies));
        col.addView(makeToggleRow(act, pal, "Send Do Not Track (DNT)", "Include DNT header in web requests",
                prefs.isSendDnt(), prefs::setSendDnt));
        col.addView(makeToggleRow(act, pal, "Pause Browsing History", "Do not record visited pages",
                prefs.isPauseHistory(), prefs::setPauseHistory));
        col.addView(makeToggleRow(act, pal, "Screenshot Protection (FLAG_SECURE)", "Always protect screen content",
                prefs.isFlagSecure(), v -> {
                    prefs.setFlagSecure(v);
                    host.onThemeChanged();
                }));
        col.addView(makeActionRow(act, pal, "Private DNS (System Settings)",
                "Copies AdGuard DNS hostname & opens Android Network settings", () -> {
                    PrivacySecurityHelper.openSystemPrivateDns(act, "dns.adguard-dns.com");
                }));
        col.addView(makeActionRow(act, pal, "Export Settings & Bookmarks Backup",
                "Copies full JSON backup to clipboard", () -> {
                    String json = prefs.exportBackupJson(host.getStore());
                    copyToClipboard(act, host, json, "BrowseZ Backup");
                }));
        col.addView(makeActionRow(act, pal, "Import Backup from Clipboard",
                "Restores saved BrowseZ JSON backup", () -> {
                    String raw = readClipboard(act);
                    boolean ok = prefs.importBackupJson(raw, host.getStore());
                    host.onShowToast(ok ? "Backup restored!" : "No valid BrowseZ backup in clipboard");
                    if (ok) { ref[0].dismiss(); host.onThemeChanged(); }
                }));

        // STORAGE
        col.addView(UiDrawables.makeLabel(act, "STORAGE", 11f, pal.accent, true));
        col.addView(makeActionRow(act, pal, "Clear Browser Cache", "Free cached web assets", host::onClearCache));
        col.addView(makeActionRow(act, pal, "Clear Site Data, Cookies & History", "Wipe all browsing traces", host::onClearSiteData));

        // CREDITS
        col.addView(UiDrawables.makeDivider(act, pal, 10));
        TextView credits = UiDrawables.makeLabel(act,
                "BrowseZ v3.3.4\nBuilt By: Z I N D H A\nUsed Model: Gemini Neon Ai\nHow to Build: GitHub Workflow",
                11.5f, pal.textSecondary, false);
        credits.setGravity(Gravity.CENTER);
        credits.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = UiDrawables.dp(act, 4);
        col.addView(credits, clp);

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    // -------------------------------------------------------------------------
    // 12. 2-Option Exit & Clear Data Dialog
    // -------------------------------------------------------------------------

    public static void showExitDialog(Activity act, Host host) {
        Prefs.Palette pal = host.getPalette();
        LinearLayout col = makeColumn(act);
        final Dialog[] ref = new Dialog[1];

        col.addView(makeHeader(act, pal, "Exit BrowseZ", "Choose normal exit or clear data on exit", () -> ref[0].dismiss()));

        CheckBox cbHistory = makeCheck(act, pal, "Clear Browsing History", true);
        CheckBox cbCache = makeCheck(act, pal, "Clear Browser Cache", true);
        CheckBox cbCookies = makeCheck(act, pal, "Clear Cookies & Site Data", false);
        CheckBox cbTabs = makeCheck(act, pal, "Close All Open Tabs", false);
        col.addView(cbHistory);
        col.addView(cbCache);
        col.addView(cbCookies);
        col.addView(cbTabs);

        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = UiDrawables.dp(act, 12);
        btns.setLayoutParams(bp);

        TextView exitNowBtn = UiDrawables.makePillButton(act, "Exit Now", false, pal);
        exitNowBtn.setOnClickListener(v -> {
            ref[0].dismiss();
            host.onStartAppExit();
        });

        TextView exitClearBtn = UiDrawables.makePillButton(act, "Exit & Clear", true, pal);
        exitClearBtn.setOnClickListener(v -> {
            ref[0].dismiss();
            host.onExitWithClear(cbHistory.isChecked(), cbCache.isChecked(), cbCookies.isChecked(), cbTabs.isChecked());
        });

        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1.rightMargin = UiDrawables.dp(act, 8);
        btns.addView(exitNowBtn, b1);
        btns.addView(exitClearBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(btns);

        ref[0] = createSheet(act, pal, col);
        ref[0].show();
    }

    private static CheckBox makeCheck(Activity act, Prefs.Palette pal, String label, boolean checked) {
        CheckBox cb = new CheckBox(act);
        cb.setText(label);
        cb.setChecked(checked);
        cb.setTextColor(pal.textPrimary);
        cb.setTextSize(13.5f);
        return cb;
    }
}
