/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.morphe.extension.shared.settings.preference.about;

import static app.morphe.extension.shared.StringRef.str;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.patches.PatchesUpdateNoticePatch;
import app.morphe.extension.shared.settings.SharedSettings;
import app.rlx.extension.shared.RlxInfo;

/**
 * The RLX about page, in the style of the Morphe about page: the RLX Patches icon, version and
 * Morphe Patches base version (GPLv3 section 7b), whether a newer RLX release is out, the switch of the
 * update notice, the link to RLX Patches, the credits and the recommended downloader, all on one screen.
 * A tap on the version shows the notes of the latest release.
 * <p>
 * The page is HTML written here and shown in a WebView with Morphe's page style
 * ({@link AboutStylesheet}); only the latest release is fetched (GitHub API).
 * <p>
 * RLX code in the package of the Morphe about page, so it can use its page style, which is not public.
 */
@SuppressWarnings("unused")
public final class RlxAboutPage {

    private static final String LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/RAMiK4/rlx-patches/releases/latest";
    private static final int CONNECTION_TIMEOUT_MILLIS = 5000;

    private static final String YTINDIR_URL = "https://github.com/RAMiK4/ytindir";
    private static final String MORPHE_PATCHES_URL = "https://github.com/MorpheApp/morphe-patches";
    // Dummy urls. Tapping the version shows the release notes, tapping the notice switches it, rather than a page.
    private static final String NOTES_LINK_PLACEHOLDER_URL = "https://rlx.patches/release-notes/";
    private static final String UPDATE_NOTICE_PLACEHOLDER_URL = "https://rlx.patches/update-notice/";
    private static final String UPDATE_NOTICE_STATE_ID = "rlx-update-notice-state";

    /**
     * Name (a string key, or the text itself if it is not a key) and page of each credit, one line each.
     */
    private static final String[][] CREDITS = {
            // The one link to Morphe on the page (GPLv3 section 7b attribution).
            {"Morphe Patches", MORPHE_PATCHES_URL},
            // Morphe's list of its contributors (and the licenses), opened over the page, as on the Morphe about page.
            {"rlx_about_contributors", MorpheAboutPreference.CREDITS_LINK_PLACEHOLDER_URL},
    };

    /**
     * The accent color in the stylesheet of the page (the color of the link icons), for the switch.
     */
    private static final Pattern STYLESHEET_ACCENT = Pattern.compile("\\.tile svg \\{[^}]*?fill: (#[0-9A-Fa-f]{6})");

    /**
     * What the RLX page adds to the stylesheet: a tighter layout, so the whole page fits on one screen
     * with its notice and Close button, the update notice switch and the trailing text of a row.
     */
    private static final String RLX_STYLESHEET = """
            .dialog-header {
                padding-top: 12px;
            }
            .app-logo {
                width: 48px;
                height: 48px;
                border-radius: 16px;
            }
            .app-name {
                font-size: 22px;
            }
            .version-card {
                margin-top: 10px;
                padding: 10px 14px;
                border-radius: 18px;
            }
            .version-status {
                margin-top: 6px;
                padding-top: 6px;
            }
            .section {
                padding: 8px 16px 0;
            }
            .section + .section {
                padding-top: 8px;
            }
            .section-title {
                margin-bottom: 4px;
            }
            .settings-group {
                border-radius: 16px;
            }
            .settings-item {
                min-height: 44px;
                padding: 8px 16px;
            }
            .rlx-notice {
                font-size: 10.5px;
                line-height: 1.4;
                opacity: 0.55;
                padding: 0 4px;
            }
            .footer, .screen.centered .footer {
                padding: 10px 16px 12px;
            }
            .close {
                height: 44px;
            }
            .rlx-trailing {
                flex-shrink: 0;
                font-size: 13px;
                opacity: 0.6;
            }
            /* The switch of Material 3: an outlined track with a small thumb when off,
               the accent with a large thumb when on. */
            .rlx-switch {
                position: relative;
                flex-shrink: 0;
                width: 52px;
                height: 32px;
                border-radius: 16px;
                border: 2px solid rgba(128, 128, 128, 0.65);
                background: rgba(128, 128, 128, 0.16);
                transition: background 150ms ease-out, border-color 150ms ease-out;
            }
            .rlx-switch::after {
                content: '';
                position: absolute;
                top: 6px;
                left: 6px;
                width: 16px;
                height: 16px;
                border-radius: 50%;
                background: rgba(128, 128, 128, 0.9);
                transition: all 150ms ease-out;
            }
            [aria-checked="true"] .rlx-switch {
                border-color: {accent};
                background: {accent};
            }
            [aria-checked="true"] .rlx-switch::after {
                top: 2px;
                left: 22px;
                width: 24px;
                height: 24px;
                background: {on-accent};
            }
            html[dir="rtl"] .rlx-switch::after {
                left: auto;
                right: 6px;
            }
            html[dir="rtl"] [aria-checked="true"] .rlx-switch::after {
                left: auto;
                right: 22px;
            }
            """;

    /**
     * Latest RLX release, such as "2.4.5", once fetched. Fetched once per app start.
     */
    @Nullable
    private static volatile String latestVersion;
    /**
     * Notes of the latest release (Markdown) and when it was published (yyyy-mm-dd), once fetched.
     */
    @Nullable
    private static volatile String latestNotes;
    @Nullable
    private static volatile String latestDate;
    private static volatile boolean latestVersionFetched;

    private RlxAboutPage() {
    }

    /**
     * Shows the page, after looking up the latest release (only the first time, and only for a few seconds).
     */
    public static void show(Context context) {
        Utils.runOnBackgroundThread(() -> {
            fetchLatestVersion();
            final String html = createHtml(context);
            Utils.runOnMainThreadNowOrLater(() -> {
                if (context instanceof Activity activity
                        && (activity.isFinishing() || activity.isDestroyed())) {
                    return;
                }
                try {
                    new RlxDialog(context, html).show();
                } catch (Exception ex) {
                    Logger.printException(() -> "Could not show the RLX about page", ex);
                }
            });
        });
    }

    /**
     * @return The latest RLX release, such as "2.6.0", or null if it is not known. Looked up once per app start;
     * call on a background thread.
     */
    @Nullable
    public static String fetchLatestRelease() {
        fetchLatestVersion();
        return latestVersion;
    }

    /**
     * @return If the RLX update notice is offered (on the about page and at app start). Builds that check for
     * updates of their own (YT Morphe) return false here while patching.
     */
    public static boolean offersUpdateNotice() {
        return true;
    }

    /**
     * @return If the [latest] release is newer than the installed RLX Patches.
     */
    public static boolean isNewerThanInstalled(String latest) {
        return compareVersions(latest, releaseOf(RlxInfo.rlxVersion())) > 0;
    }

    private static void fetchLatestVersion() {
        if (latestVersionFetched || !Utils.isNetworkConnected()) return;
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(LATEST_RELEASE_API_URL).openConnection();
            connection.setConnectTimeout(CONNECTION_TIMEOUT_MILLIS);
            connection.setReadTimeout(CONNECTION_TIMEOUT_MILLIS);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            try {
                if (connection.getResponseCode() == HttpURLConnection.HTTP_OK) {
                    JSONObject release = new JSONObject(read(connection.getInputStream()));
                    String tag = release.getString("tag_name");
                    latestNotes = release.optString("body", "").trim();
                    final String published = release.optString("published_at", "");
                    latestDate = published.length() >= 10 ? published.substring(0, 10) : null;
                    latestVersion = tag.startsWith("v") ? tag.substring(1) : tag;
                }
                // Any answer counts, so a missing release is not asked for again on every tap.
                latestVersionFetched = true;
            } finally {
                connection.disconnect();
            }
        } catch (Exception ex) {
            Logger.printInfo(() -> "Could not fetch the latest RLX release", ex);
        }
    }

    private static String read(InputStream stream) throws Exception {
        try (stream) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;
            while ((length = stream.read(buffer)) != -1) out.write(buffer, 0, length);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    /**
     * @return The release a version belongs to: "2.4.5" for the test build "2.4.5-build12".
     */
    private static String releaseOf(String version) {
        final int build = version.indexOf("-build");
        return build < 0 ? version : version.substring(0, build);
    }

    /**
     * @return Negative, zero or positive as version a is older than, the same as or newer than b.
     */
    static int compareVersions(String a, String b) {
        String[] partsA = a.split("[.-]");
        String[] partsB = b.split("[.-]");
        for (int i = 0, length = Math.max(partsA.length, partsB.length); i < length; i++) {
            final int numberA = i < partsA.length ? parseNumber(partsA[i]) : 0;
            final int numberB = i < partsB.length ? parseNumber(partsB[i]) : 0;
            if (numberA != numberB) return Integer.compare(numberA, numberB);
        }
        return 0;
    }

    private static int parseNumber(String part) {
        try {
            return Integer.parseInt(part);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /**
     * @return The string of an RLX string key, or the text itself.
     */
    private static String textOf(String keyOrText) {
        return keyOrText.startsWith("rlx_") ? str(keyOrText) : keyOrText;
    }

    private static String nonBreaking(String text) {
        return text.replace("-", "&#8209;");
    }

    /**
     * A row that opens a link: its title, an optional second line and an optional text before the chevron.
     */
    private static void appendLinkRow(StringBuilder html, String url, String title,
                                      @Nullable String subtitle, @Nullable String trailing) {
        html.append("<a href=\"").append(AboutDialogStyle.escapeHtml(url)).append("\" class=\"settings-item\">")
                .append("<div class=\"item-text\"><div class=\"item-title\">")
                .append(AboutDialogStyle.escapeHtml(title)).append("</div>");
        if (subtitle != null) {
            html.append("<div class=\"item-subtitle\">").append(AboutDialogStyle.escapeHtml(subtitle)).append("</div>");
        }
        html.append("</div>");
        if (trailing != null) {
            html.append("<span class=\"rlx-trailing\">").append(AboutDialogStyle.escapeHtml(trailing)).append("</span>");
        }
        html.append(AboutDialogStyle.chevron()).append("</a>");
    }

    /**
     * @return The start of the document with the RLX additions to the stylesheet, in the colors of the page.
     */
    private static String documentStart(Context context) {
        final String start = AboutDialogStyle.documentStart(context);
        Matcher matcher = STYLESHEET_ACCENT.matcher(start);
        // Morphe's teal, if the stylesheet no longer has the accent where it is looked for.
        final String accent = matcher.find() ? matcher.group(1) : "#00AFAE";
        final int color = Integer.parseInt(accent.substring(1), 16);
        final int luma = (299 * ((color >> 16) & 0xFF) + 587 * ((color >> 8) & 0xFF) + 114 * (color & 0xFF)) / 1000;
        final String css = RLX_STYLESHEET
                .replace("{accent}", accent)
                // Whichever of black and white stands out of the accent, as Morphe picks it.
                .replace("{on-accent}", luma >= 128 ? "#101010" : "#FFFFFF");
        final int end = start.lastIndexOf("</style>");
        return end < 0 ? start : start.substring(0, end) + css + start.substring(end);
    }

    private static String createHtml(Context context) {
        final String version = RlxInfo.rlxVersion();
        final String release = releaseOf(version);
        final boolean testBuild = !release.equals(version);

        StringBuilder html = new StringBuilder(documentStart(context))
                .append(AboutDialogStyle.pageStart(true));

        // Icon and name of RLX Patches (the icon of the source in Morphe Manager).
        html.append("<div class=\"dialog-header\"><div class=\"about-header\">")
                .append("<div class=\"app-logo\" style=\"padding:0;background:none;overflow:hidden\">")
                .append("<img alt=\"\" style=\"display:block;width:100%;height:100%\" src=\"data:image/png;base64,")
                .append(RlxInfo.iconBase64()).append("\"/></div>")
                .append("<div class=\"app-name\">RLX Patches</div></div>");

        // Version, the Morphe base, and whether a newer release is out (nothing while that is not known).
        // A tap shows the notes of the latest release, if there are any.
        final String latest = latestVersion;
        final String notes = latestNotes;
        final boolean hasNotes = latest != null && notes != null && !notes.isEmpty();
        // Newer (positive), the same (zero) or older (negative) than the installed release; -1 while not known.
        final int comparison = latest == null ? -1 : compareVersions(latest, release);
        html.append("<div class=\"version-card\"");
        if (hasNotes) {
            html.append(" style=\"cursor:pointer\" onclick=\"location.href='")
                    .append(NOTES_LINK_PLACEHOLDER_URL).append("'\"");
        }
        html.append("><div class=\"version-label-row\"><span class=\"version-label\">")
                .append(str("morphe_settings_about_version")).append("</span>");
        // Up to date beside the label rather than on a line of its own, so the page fits on one screen.
        html.append("<span style=\"display:flex;align-items:center;gap:4px\">");
        if (testBuild) {
            html.append("<span class=\"badge\">").append(str("rlx_about_test_build")).append("</span>");
        } else if (comparison == 0) {
            html.append("<span class=\"badge\">")
                    .append(str("morphe_settings_about_links_dev_header_up_to_date")).append("</span>");
        }
        if (hasNotes && !testBuild) {
            html.append(AboutDialogStyle.chevron());
        }
        html.append("</span>");
        html.append("</div><div class=\"version\" style=\"font-size:20px;line-height:24px;margin-top:2px\">")
                .append(nonBreaking(AboutDialogStyle.isolateLtr(version))).append("</div>")
                .append("<div class=\"version-hint\" style=\"margin-top:2px\">")
                .append(nonBreaking(str("rlx_about_component",
                        AboutDialogStyle.isolateLtr(RlxInfo.morpheBaseVersion()))))
                .append("</div>");
        // The app the patches are applied to, and its version.
        final String appVersion = Utils.getAppVersionName();
        if (appVersion != null && !appVersion.isEmpty()) {
            html.append("<div class=\"version-hint\" style=\"margin-top:2px\">")
                    .append(nonBreaking(str("rlx_about_app_version", RlxInfo.appName(),
                            AboutDialogStyle.isolateLtr(appVersion))))
                    .append("</div>");
        }

        if (latest != null) {
            if (comparison > 0) {
                html.append("<div class=\"version-status update\"><div class=\"version-status-text\">")
                        .append(nonBreaking(str("morphe_settings_about_update_available",
                                AboutDialogStyle.isolateLtr(latest))))
                        .append("<div class=\"version-hint\">")
                        .append(str("morphe_settings_about_update_hint"))
                        .append("</div></div><a href=\"").append(MorpheAboutPreference.MANAGER_LINK_PLACEHOLDER_URL)
                        // The card opens the notes; the button only opens Morphe Manager.
                        .append("\" onclick=\"event.stopPropagation()\" class=\"update-button\">")
                        .append(AboutDialogStyle.downloadIcon())
                        .append(str("morphe_settings_update"))
                        .append("</a></div>");
            }
        }
        html.append("</div></div>"); // End of .version-card and .dialog-header.

        // Updates: the in-app notice of a new RLX release (Morphe's setting, which RLX shows here), with a switch.
        if (offersUpdateNotice()) {
            html.append("<div class=\"section\">")
                    .append(AboutDialogStyle.sectionTitle(str("rlx_about_updates")))
                    .append("<div class=\"settings-group\"><a href=\"").append(UPDATE_NOTICE_PLACEHOLDER_URL)
                    .append("\" class=\"settings-item\" role=\"switch\" id=\"").append(UPDATE_NOTICE_STATE_ID)
                    .append("\" aria-checked=\"").append(isUpdateNoticeOn()).append("\">")
                    .append("<div class=\"item-text\"><div class=\"item-title\">")
                    .append(AboutDialogStyle.escapeHtml(str("rlx_update_notice_title")))
                    .append("</div><div class=\"item-subtitle\">")
                    .append(AboutDialogStyle.escapeHtml(str("rlx_update_notice_summary")))
                    .append("</div></div><span class=\"rlx-switch\"></span></a></div></div>");
        }

        // Links: the repository of RLX Patches.
        html.append("<div class=\"section\">")
                .append(AboutDialogStyle.sectionTitle(str("rlx_about_links")))
                .append("<div class=\"settings-group\">");
        appendLinkRow(html, RlxInfo.REPOSITORY_URL, "RLX Patches", null, "GitHub");
        html.append("</div></div>");

        // Credits.
        html.append("<div class=\"section\">")
                .append(AboutDialogStyle.sectionTitle(str("rlx_about_credits")))
                .append("<div class=\"settings-group\">");
        for (String[] credit : CREDITS) {
            appendLinkRow(html, credit[1], textOf(credit[0]), null, null);
        }
        html.append("</div></div>");

        // The downloader the quick download menu opens.
        html.append("<div class=\"section\">")
                .append(AboutDialogStyle.sectionTitle(str("rlx_about_external_downloader")))
                .append("<div class=\"settings-group\">");
        appendLinkRow(html, YTINDIR_URL, "YTindir", str("rlx_about_ytindir_summary"), null);
        html.append("</div></div>");

        // Not affiliated, and the license.
        html.append("<div class=\"section\"><div class=\"rlx-notice\">")
                .append(AboutDialogStyle.escapeHtml(str("rlx_about_notice")))
                .append("</div></div>");

        html.append(AboutDialogStyle.pageEnd(str("morphe_settings_close"), null))
                .append(AboutDialogStyle.DOCUMENT_END);
        return html.toString();
    }

    /**
     * @return If the in-app notice of a new RLX release is on.
     */
    private static boolean isUpdateNoticeOn() {
        return SharedSettings.PATCHES_UPDATE_NOTICE.get() != PatchesUpdateNoticePatch.UpdateNoticeType.OFF;
    }

    private static void toggleUpdateNotice() {
        SharedSettings.PATCHES_UPDATE_NOTICE.save(
                SharedSettings.PATCHES_UPDATE_NOTICE.get() == PatchesUpdateNoticePatch.UpdateNoticeType.OFF
                        ? PatchesUpdateNoticePatch.UpdateNoticeType.STABLE
                        : PatchesUpdateNoticePatch.UpdateNoticeType.OFF);
    }

    /**
     * @return The page of the notes of the latest release.
     */
    private static String createNotesHtml(Context context) {
        StringBuilder html = new StringBuilder(AboutDialogStyle.documentStart(context))
                .append(AboutDialogStyle.pageStart(false))
                .append("<div class=\"dialog-header\"><div class=\"dialog-title\">RLX Patches ")
                .append(nonBreaking(AboutDialogStyle.isolateLtr(String.valueOf(latestVersion))))
                .append("</div>");
        final String date = latestDate;
        if (date != null) {
            html.append("<div class=\"dialog-subtitle\">").append(AboutDialogStyle.isolateLtr(date)).append("</div>");
        }
        html.append("</div><div class=\"section license-body\" style=\"padding-top:0;line-height:1.5\">")
                .append(markdownToHtml(String.valueOf(latestNotes)))
                .append("</div>")
                .append(AboutDialogStyle.pageEnd(str("morphe_settings_close"), null))
                .append(AboutDialogStyle.DOCUMENT_END);
        return html.toString();
    }

    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\[([^\\]]+)\\]\\((https?://[^)\\s]+)\\)");
    private static final Pattern BARE_URL = Pattern.compile("(?<![\"'>=])(https?://[^\\s<]+)");
    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern CODE = Pattern.compile("`([^`]+)`");
    private static final Pattern DETAILS = Pattern.compile("(?i)</?details[^>]*>");
    private static final Pattern SUMMARY = Pattern.compile("(?i)<summary[^>]*>(.*?)</summary>");
    private static final Pattern TAG = Pattern.compile("<[^>]+>");

    /**
     * The Markdown of release notes as HTML: headings, lists, paragraphs, links, bold and code.
     * The sections GitHub shows collapsed ({@code <details><summary>Title</summary>}) are shown open,
     * with their title as a heading.
     */
    static String markdownToHtml(String markdown) {
        StringBuilder html = new StringBuilder();
        boolean inList = false;
        StringBuilder paragraph = new StringBuilder();
        for (String raw : markdown.replace("\r", "").split("\n")) {
            String line = DETAILS.matcher(raw.trim()).replaceAll("").trim();
            Matcher summary = SUMMARY.matcher(line);
            if (summary.find()) {
                line = "## " + TAG.matcher(summary.group(1)).replaceAll("").trim();
            }
            final boolean item = line.startsWith("- ") || line.startsWith("* ");
            // An indented line goes on with the list item before it.
            if (inList && !item && !line.isEmpty() && Character.isWhitespace(raw.charAt(0))) {
                html.insert(html.length() - "</li>".length(), " " + inline(line));
                continue;
            }
            if (line.isEmpty() || item || line.startsWith("#")) {
                if (paragraph.length() > 0) {
                    html.append("<p>").append(paragraph).append("</p>");
                    paragraph.setLength(0);
                }
                if (!item && inList) {
                    html.append("</ul>");
                    inList = false;
                }
            }
            if (line.isEmpty()) continue;
            if (line.startsWith("#")) {
                html.append("<h2>").append(inline(line.replaceFirst("^#+\\s*", ""))).append("</h2>");
            } else if (item) {
                if (!inList) {
                    html.append("<ul style=\"padding-inline-start:20px;margin:8px 0\">");
                    inList = true;
                }
                html.append("<li style=\"margin:4px 0\">").append(inline(line.substring(2))).append("</li>");
            } else {
                if (paragraph.length() > 0) paragraph.append(' ');
                paragraph.append(inline(line));
            }
        }
        if (paragraph.length() > 0) html.append("<p>").append(paragraph).append("</p>");
        if (inList) html.append("</ul>");
        return html.toString();
    }

    private static String inline(String text) {
        String html = AboutDialogStyle.escapeHtml(text);
        html = CODE.matcher(html).replaceAll("<code>$1</code>");
        html = BOLD.matcher(html).replaceAll("<b>$1</b>");
        Matcher link = MARKDOWN_LINK.matcher(html);
        StringBuffer out = new StringBuffer();
        while (link.find()) {
            link.appendReplacement(out, Matcher.quoteReplacement(
                    "<a href=\"" + link.group(2) + "\">" + link.group(1) + "</a>"));
        }
        link.appendTail(out);
        return BARE_URL.matcher(out.toString()).replaceAll("<a href=\"$1\">$1</a>");
    }

    /**
     * The about page, which also opens the release notes over itself.
     */
    private static final class RlxDialog extends AboutWebViewDialog {
        RlxDialog(Context context, String html) {
            super(context, html, false);
        }

        @Override
        protected WebViewClient createWebViewClient() {
            final Dialog dialog = this;
            return new AboutLinksWebClient(getContext(), dialog) {
                @Override
                public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    if (UPDATE_NOTICE_PLACEHOLDER_URL.equals(request.getUrl().toString())) {
                        toggleUpdateNotice();
                        view.evaluateJavascript("document.getElementById('" + UPDATE_NOTICE_STATE_ID
                                + "').setAttribute('aria-checked','" + isUpdateNoticeOn() + "')", null);
                        return true;
                    }
                    if (NOTES_LINK_PLACEHOLDER_URL.equals(request.getUrl().toString())) {
                        try {
                            new AboutWebViewDialog(dialog.getContext(), createNotesHtml(dialog.getContext()), false).show();
                        } catch (Exception ex) {
                            Logger.printException(() -> "Could not show the release notes", ex);
                        }
                        return true;
                    }
                    return super.shouldOverrideUrlLoading(view, request);
                }
            };
        }
    }
}
