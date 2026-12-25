package org.mzgram.settings.info;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.view.View;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Draws one {@link InfoScene} in the colours of the current theme. Everything is laid out on a
 * 160 x 200 grid and scaled to the view, so the picture looks the same on every screen. There are
 * no words in the pictures, only shapes, icons and numbers, so they need no translation.
 */
final class InfoSceneView extends View {

    static final float W = 160f;
    static final float H = 200f;

    private final InfoScene scene;
    private final boolean on;
    private final Theme.ResourcesProvider resourcesProvider;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final HashMap<Integer, Drawable> icons = new HashMap<>();

    private final ArrayList<RectF> rings = new ArrayList<>();
    private final ArrayList<Boolean> ringShown = new ArrayList<>();

    private float s = 1f;
    private int accent;

    InfoSceneView(Context context, InfoScene scene, boolean on, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.scene = scene;
        this.on = on;
        this.resourcesProvider = resourcesProvider;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        ringLine.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.LEFT);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(width, Math.round(width * H / W));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        s = getWidth() / W;
        accent = color(Theme.key_featuredStickers_addButton);
        rings.clear();
        ringShown.clear();
        canvas.save();
        path.reset();
        rect.set(0, 0, getWidth(), getHeight());
        path.addRoundRect(rect, u(12), u(12), Path.Direction.CW);
        canvas.clipPath(path);
        switch (scene.frame) {
            case "list":
                drawList(canvas);
                break;
            case "profile":
                drawProfile(canvas);
                break;
            case "drawer":
                drawDrawer(canvas);
                break;
            case "notif":
                drawNotifications(canvas);
                break;
            case "settings":
                drawSettings(canvas);
                break;
            case "media":
                drawMedia(canvas);
                break;
            case "cap":
                drawCaption(canvas);
                break;
            case "chat":
            default:
                drawChat(canvas);
                break;
        }
        drawRings(canvas);
        canvas.restore();
    }

    // ======================================================================
    // Chat
    // ======================================================================

    private void drawChat(Canvas canvas) {
        int wallpaper = color(Theme.key_chat_wallpaper);
        if (wallpaper == 0) {
            wallpaper = color(Theme.key_windowBackgroundGray);
        }
        canvas.drawColor(wallpaper);
        float top = 0;
        float bottom = H;
        InfoScene.Element input = null;
        InfoScene.Element menu = null;
        InfoScene.Element panel = null;
        InfoScene.Element attach = null;
        for (InfoScene.Element e : scene.elements) {
            switch (e.name()) {
                case "hdr":
                    if (e.self.shown(on)) {
                        drawChatHeader(canvas, e);
                    }
                    markIf(e.self, 0, 0, W, 28);
                    top = 28;
                    break;
                case "inp":
                    input = e;
                    bottom = H - 26;
                    break;
                case "menu":
                    menu = e;
                    break;
                case "pnl":
                    panel = e;
                    break;
                case "att":
                    attach = e;
                    break;
            }
        }
        inputBottom = H;
        if (panel != null) {
            inputBottom = H - PANEL_HEIGHT;
            bottom = input != null ? inputBottom - 26 : inputBottom;
        }
        float y = top + 5;
        for (InfoScene.Element e : scene.elements) {
            switch (e.name()) {
                case "pinbar":
                    y = drawPinnedBar(canvas, e, top) + 4;
                    break;
                case "in":
                case "out":
                    y = drawBubble(canvas, e, y) + 5;
                    break;
                case "svc":
                    y = drawService(canvas, e, y) + 5;
                    break;
                case "stk":
                    y = drawSticker(canvas, e, y) + 5;
                    break;
                case "round":
                    y = drawRound(canvas, e, y) + 5;
                    break;
                case "greet":
                    y = drawGreeting(canvas, e, y) + 5;
                    break;
                case "gap":
                    y += e.number("h", on, 10);
                    break;
                case "down":
                    drawGoDown(canvas, e, bottom);
                    break;
            }
        }
        if (input != null) {
            drawInput(canvas, input);
        }
        if (panel != null) {
            drawStickerPanel(canvas, panel);
        }
        if (menu != null) {
            drawPopupMenu(canvas, menu, top + 8, bottom);
        }
        if (attach != null) {
            drawAttachSheet(canvas, attach);
        }
    }

    private static final float PANEL_HEIGHT = 74;
    private static final String[] STICKERS = {"\uD83D\uDC31", "\uD83D\uDC36", "\uD83E\uDD8A", "\uD83D\uDC38", "\uD83D\uDC3C",
            "\uD83D\uDC35", "\uD83D\uDC30", "\uD83D\uDC3B", "\uD83D\uDC28", "\uD83D\uDC2F"};
    private float inputBottom = H;

    /** A card in an empty chat: a title, a line of text and a sticker to say hello with. */
    private float drawGreeting(Canvas canvas, InfoScene.Element e, float y) {
        float width = W * 0.62f;
        float left = (W - width) / 2;
        float height = 66;
        if (e.self.shown(on)) {
            fillRect(canvas, left, y, left + width, y + height, 10, color(Theme.key_chat_serviceBackground));
            int serviceText = color(Theme.key_chat_serviceText);
            bar(canvas, W / 2 - 26, y + 6, 52, 3.8f, serviceText);
            bar(canvas, W / 2 - 34, y + 13, 68, 3f, ColorUtils.setAlphaComponent(serviceText, 0xB0));
            if (e.option("s") == null || e.has("s", on)) {
                text(canvas, "\uD83D\uDC4B", W / 2, y + 52, 30, 0xFF000000, false, Paint.Align.CENTER);
            }
        }
        markIf(e, "s", W / 2 - 22, y + 20, W / 2 + 22, y + 62);
        markIf(e.self, left, y, left + width, y + height);
        return y + height;
    }

    /** The sticker panel under the input field: set tabs, trending sets and your stickers. */
    private void drawStickerPanel(Canvas canvas, InfoScene.Element e) {
        float top = H - PANEL_HEIGHT;
        if (!e.self.shown(on)) {
            markIf(e.self, 0, top, W, H);
            return;
        }
        fillRect(canvas, 0, top, W, H, 0, color(Theme.key_chat_emojiPanelBackground));
        int iconColor = color(Theme.key_chat_emojiPanelIcon);
        float x = 10;
        icon(canvas, R.drawable.msg_recent, x, top + 8, 9, iconColor);
        x += 16;
        if (e.option("grp") != null) {
            // The sticker set of this group.
            if (e.has("grp", on)) {
                circle(canvas, x, top + 8, 5, avatarColor(2));
            }
            markIf(e, "grp", x - 7, top + 1, x + 7, top + 15);
            x += 16;
        }
        for (int i = 0; x < W - 6; i++) {
            text(canvas, STICKERS[i % STICKERS.length], x, top + 11, 8, 0xFF000000, false, Paint.Align.CENTER);
            x += 16;
        }
        float y = top + 18;
        if (e.option("trend") != null) {
            // New popular sticker sets with an "add" button.
            if (e.has("trend", on)) {
                bar(canvas, 8, y + 1, 40, 3.4f, accent);
                fillRect(canvas, W - 28, y - 0.5f, W - 8, y + 5.5f, 3, accent);
                for (int i = 0; i < 5; i++) {
                    text(canvas, STICKERS[(i + 5) % STICKERS.length], 18 + i * 31, y + 24, 17, 0xFF000000, false, Paint.Align.CENTER);
                }
            }
            markIf(e, "trend", 4, y - 3, W - 4, y + 28);
            y += 30;
        }
        bar(canvas, 8, y + 1, 30, 3.4f, ColorUtils.setAlphaComponent(iconColor, 0xAA));
        for (int i = 0; y + 26 < H; i++) {
            for (int j = 0; j < 5; j++) {
                text(canvas, STICKERS[(i * 5 + j) % STICKERS.length], 18 + j * 31, y + 24, 17, 0xFF000000, false, Paint.Align.CENTER);
            }
            y += 26;
        }
    }

    /** The attach menu: the camera tile, recent photos and the tabs along the bottom. */
    private void drawAttachSheet(Canvas canvas, InfoScene.Element e) {
        float top = H - 116;
        fillRect(canvas, 0, 0, W, top + 10, 0, 0x55000000);
        fillRect(canvas, 0, top, W, H, 10, color(Theme.key_dialogBackground));
        bar(canvas, W / 2 - 10, top + 4, 20, 2.4f, ColorUtils.setAlphaComponent(color(Theme.key_dialogTextGray2), 0x66));
        float cell = (W - 16) / 3f;
        boolean camera = e.option("cam") == null || e.has("cam", on);
        for (int i = 0; i < 6; i++) {
            float l = 4 + (i % 3) * (cell + 4);
            float t = top + 12 + (i / 3) * (cell * 0.8f + 4);
            if (i == 0 && camera) {
                fillRect(canvas, l, t, l + cell, t + cell * 0.8f, 3, 0xFF2B2B2B);
                icon(canvas, R.drawable.msg_camera, l + cell / 2, t + cell * 0.4f, 13, 0xFFFFFFFF);
            } else {
                int photo = i == 0 ? 5 : i;
                fillRect(canvas, l, t, l + cell, t + cell * 0.8f, 3, ColorUtils.setAlphaComponent(avatarColor(photo), 0xAA));
            }
        }
        markIf(e, "cam", 4, top + 12, 4 + cell, top + 12 + cell * 0.8f);
        float y = H - 14;
        ArrayList<Integer> tabs = new ArrayList<>();
        tabs.add(R.drawable.msg_photos);
        tabs.add(R.drawable.msg_filled_data_files);
        tabs.add(R.drawable.msg_location);
        boolean money = e.option("money") != null;
        int count = tabs.size() + (money ? 1 : 0);
        float step = (W - 8) / count;
        for (int i = 0; i < count; i++) {
            float cx = 4 + step * i + step / 2;
            if (money && i == count - 1) {
                // The tab that sends money from the wallet.
                if (e.has("money", on)) {
                    circle(canvas, cx, y, 7.5f, color(Theme.key_chat_attachLocationBackground));
                    text(canvas, "$", cx, y + 3, 9, 0xFFFFFFFF, true, Paint.Align.CENTER);
                }
                markIf(e, "money", cx - 10, y - 10, cx + 10, y + 10);
            } else {
                circle(canvas, cx, y, 7.5f, i == 0 ? color(Theme.key_chat_attachGalleryBackground) : avatarColor(i + 2));
                icon(canvas, tabs.get(i), cx, y, 9, 0xFFFFFFFF);
            }
        }
    }

    private void drawChatHeader(Canvas canvas, InfoScene.Element e) {
        boolean pill = e.option("pill") != null && e.has("pill", on);
        int barColor = color(Theme.key_actionBarDefault);
        if (pill) {
            // Floating pills: a round back button, the name in a pill and round buttons on the right.
            circle(canvas, 11, 14, 9.5f, barColor);
            fillRect(canvas, 22, 4, e.has("noav", on) ? 70 : 88, 24, 10, barColor);
        } else {
            fillRect(canvas, 0, 0, W, 28, 0, barColor);
        }
        markIf(e, "pill", 0, 1, W, 27);
        int iconColor = color(Theme.key_actionBarDefaultIcon);
        icon(canvas, R.drawable.ic_ab_back, 11, 14, 12, iconColor);
        if (e.has("bk", on)) {
            // How many messages wait in other chats.
            fillRect(canvas, 12, 15, 22, 22, 3.5f, ColorUtils.setAlphaComponent(iconColor, 0x40));
            text(canvas, "3", 17, 20.8f, 5.2f, iconColor, true, Paint.Align.CENTER);
        }
        markIf(e, "bk", 3, 5, 24, 24);
        boolean avatar = !e.has("noav", on);
        boolean centered = e.option("c") != null && e.has("c", on);
        float nameX = 24;
        if (centered) {
            if (avatar) {
                circle(canvas, W - 16, 14, 8, avatarColor(0));
            }
            nameX = W / 2 - 19;
        } else if (avatar) {
            circle(canvas, 31, 14, 8, avatarColor(0));
            markIf(e, "av", 23, 6, 39, 22);
            nameX = 43;
        }
        markIf(e, "c", 24, 5, W - 4, 23);
        bar(canvas, nameX, 8.5f, 38, 4.5f, ColorUtils.setAlphaComponent(color(Theme.key_actionBarDefaultTitle), 0xE6));
        if (e.has("st", on) || e.bare || e.option("st") == null) {
            if (!e.has("nost", on)) {
                int statusColor = e.has("online", on) ? accentOn(color(Theme.key_actionBarDefault)) : color(Theme.key_actionBarDefaultSubtitle);
                bar(canvas, centered ? W / 2 - 12 : nameX, 16.5f, e.has("typing", on) ? 30 : 24, 3.2f, statusColor);
            }
        }
        if (centered) {
            return;
        }
        markIf(e, "online", nameX - 2, 14.5f, nameX + 28, 21.5f);
        markIf(e, "typing", nameX - 2, 14.5f, nameX + 32, 21.5f);
        markIf(e, "nost", nameX - 2, 14.5f, nameX + 28, 21.5f);
        float x = W - 10;
        boolean any = false;
        for (InfoScene.Part part : e.options) {
            int res = iconRes(part.name);
            if (res == 0) {
                continue;
            }
            any = true;
            if (part.shown(on)) {
                if (pill) {
                    circle(canvas, x, 14, 8.5f, barColor);
                }
                icon(canvas, res, x, 14, 11, iconColor);
            }
            if (part.marked()) {
                mark(x - 7, 7, x + 7, 21, part.shown(on));
            }
            x -= pill ? 19 : 16;
        }
        if (!any) {
            if (pill) {
                circle(canvas, x, 14, 8.5f, barColor);
            }
            icon(canvas, R.drawable.ic_ab_other, x, 14, 11, iconColor);
        }
    }

    private float drawPinnedBar(Canvas canvas, InfoScene.Element e, float top) {
        boolean shown = e.self.shown(on);
        if (shown) {
            fillRect(canvas, 0, top, W, top + 16, 0, color(Theme.key_chat_topPanelBackground));
            fillRect(canvas, 6, top + 3, 7.6f, top + 13, 1, accent);
            bar(canvas, 11, top + 4, 34, 3.4f, accent);
            bar(canvas, 11, top + 9.5f, 60, 3f, ColorUtils.setAlphaComponent(color(Theme.key_chat_topPanelTitle), 0x88));
            icon(canvas, R.drawable.msg_pin, W - 10, top + 8, 9, color(Theme.key_chat_topPanelLine));
        }
        markIf(e.self, 0, top, W, top + 16);
        return top + 16;
    }

    /** Lays out (and, when draw is true, draws) a message bubble; returns its bottom. */
    private float drawBubble(Canvas canvas, InfoScene.Element e, float y) {
        boolean out = "out".equals(e.name());
        boolean visible = e.self.shown(on);
        boolean bare = e.bare;
        float maxWidth = 112;
        float width = maxWidth * e.number("w", on, out ? 0.58f : 0.66f);
        boolean avatarSpace = !out && e.option("av") != null;
        boolean select = e.option("sel") != null;
        float left = out ? W - 6 - width : 6 + (avatarSpace ? 16 : 0) + (select ? 12 : 0);
        float height = bubbleContent(null, e, left, y, width, out, bare);
        int fadeLayer = -1;
        if (visible && e.has("fade", on)) {
            fadeLayer = canvas.saveLayerAlpha(u(left - 6), u(y - 2), u(left + width + 20), u(y + height + 2), 0x73);
        }
        if (visible) {
            float radius = e.number("rad", on, 9);
            int bubbleColor = color(out ? Theme.key_chat_outBubble : Theme.key_chat_inBubble);
            fillRect(canvas, left, y, left + width, y + height, radius, bubbleColor);
            if (e.has("tail", on)) {
                // The little corner that points at the sender.
                float bottomY = y + height;
                path.reset();
                if (out) {
                    path.moveTo(u(left + width - 6), u(bottomY - 9));
                    path.lineTo(u(left + width + 4), u(bottomY));
                    path.lineTo(u(left + width - 8), u(bottomY));
                } else {
                    path.moveTo(u(left + 6), u(bottomY - 9));
                    path.lineTo(u(left - 4), u(bottomY));
                    path.lineTo(u(left + 8), u(bottomY));
                }
                path.close();
                fill.setColor(bubbleColor);
                canvas.drawPath(path, fill);
            }
            bubbleContent(canvas, e, left, y, width, out, bare);
            if (avatarSpace && e.has("av", on)) {
                circle(canvas, 6 + 7, y + height - 7, 6.5f, avatarColor(1));
            }
            if (!out && e.has("share", on)) {
                // The round share button beside a channel post.
                circle(canvas, left + width + 10, y + height - 8, 7, color(Theme.key_chat_serviceBackground));
                icon(canvas, R.drawable.share_arrow, left + width + 10, y + height - 8, 9, color(Theme.key_chat_serviceText));
            }
            if (select) {
                boolean checked = e.has("sel", on);
                float cx = out ? 10 : 6 + 5;
                if (checked) {
                    circle(canvas, cx, y + height / 2, 4.5f, accent);
                    checkMark(canvas, cx, y + height / 2, 2.6f, 0xFFFFFFFF, 1.1f);
                } else {
                    ring(canvas, cx, y + height / 2, 4.5f, ColorUtils.setAlphaComponent(0xFFFFFFFF, 0xCC), 1f);
                }
            }
        }
        if (fadeLayer >= 0) {
            canvas.restoreToCount(fadeLayer);
        }
        markIf(e, "fade", left - 1, y - 1, left + width + 1, y + height + 1);
        if (avatarSpace) {
            markIf(e, "av", 4, y + height - 16, 22, y + height + 2);
        }
        if (select) {
            float cx = out ? 10 : 6 + 5;
            markIf(e, "sel", cx - 7, y + height / 2 - 7, cx + 7, y + height / 2 + 7);
        }
        markIf(e.self, left, y, left + width, y + height);
        if (!out) {
            markIf(e, "share", left + width + 1, y + height - 17, left + width + 19, y + height + 1);
        }
        if (out) {
            markIf(e, "tail", left + width - 10, y + height - 11, left + width + 6, y + height + 2);
        } else {
            markIf(e, "tail", left - 6, y + height - 11, left + 10, y + height + 2);
        }
        if (e.option("tip") != null) {
            // A hint that pops up over the message's time.
            float tipRight = left + width - 2;
            float tipLeft = tipRight - 46;
            float tipTop = y - 20;
            if (visible && e.has("tip", on)) {
                int tipBack = ColorUtils.setAlphaComponent(0xFF000000, 0xCC);
                fillRect(canvas, tipLeft, tipTop, tipRight, tipTop + 17, 5, tipBack);
                int tipText = ColorUtils.setAlphaComponent(0xFFFFFFFF, 0xD0);
                bar(canvas, tipLeft + 5, tipTop + 4, 34, 3, tipText);
                bar(canvas, tipLeft + 5, tipTop + 10, 26, 3, tipText);
            }
            markIf(e, "tip", tipLeft - 1, tipTop - 1, tipRight + 1, tipTop + 18);
        }
        float bottom = y + height;
        if (e.option("kb") != null) {
            boolean kb = e.has("kb", on);
            float half = (width - 2) / 2;
            if (kb && visible) {
                int service = color(Theme.key_chat_serviceBackground);
                fillRect(canvas, left, bottom + 2, left + half, bottom + 14, 5, service);
                fillRect(canvas, left + half + 2, bottom + 2, left + width, bottom + 14, 5, service);
                int serviceText = ColorUtils.setAlphaComponent(color(Theme.key_chat_serviceText), 0xB0);
                bar(canvas, left + half / 2 - 10, bottom + 6.5f, 20, 3, serviceText);
                bar(canvas, left + half + 2 + half / 2 - 10, bottom + 6.5f, 20, 3, serviceText);
            }
            markIf(e, "kb", left, bottom + 2, left + width, bottom + 14);
            bottom += 14;
        }
        return bottom;
    }

    private float bubbleContent(Canvas canvas, InfoScene.Element e, float left, float top, float width, boolean out, boolean bare) {
        boolean draw = canvas != null;
        float pad = 6;
        float x = left + pad;
        float inner = width - pad * 2;
        float y = top + pad;
        int textColor = color(out ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn);
        int textBar = ColorUtils.setAlphaComponent(textColor, 0x8C);
        int timeColor = color(out ? Theme.key_chat_outTimeText : Theme.key_chat_inTimeText);
        int nameColor = color(out ? Theme.key_chat_outForwardedNameText : Theme.key_chat_inForwardedNameText);

        if (e.option("nm") != null) {
            if (draw && e.has("nm", on)) {
                bar(canvas, x, y, inner * 0.45f, 4, avatarColor(2));
            }
            if (draw) {
                markIf(e, "nm", x - 2, y - 2, x + inner * 0.45f + 2, y + 6);
            }
            y += 7;
        }
        if (e.option("fw") != null) {
            boolean withDate = e.option("fwd") != null;
            float nameWidth = inner * (withDate ? 0.4f : 0.5f);
            if (draw && e.has("fw", on)) {
                icon(canvas, R.drawable.msg_forward, x + 3.5f, y + 2.5f, 7, nameColor);
                bar(canvas, x + 9, y + 0.8f, nameWidth, 3.4f, nameColor);
            }
            if (draw) {
                markIf(e, "fw", x - 2, y - 2, x + 9 + nameWidth + 2, y + 7);
            }
            if (withDate) {
                // " · date": when the message was first sent, after the name.
                float dateLeft = x + 9 + nameWidth + 3;
                float dateWidth = Math.min(inner * 0.3f, x + inner - dateLeft);
                if (draw && e.has("fwd", on)) {
                    bar(canvas, dateLeft, y + 1, dateWidth, 3f, ColorUtils.setAlphaComponent(nameColor, 0xA0));
                }
                if (draw) {
                    markIf(e, "fwd", dateLeft - 2, y - 2, dateLeft + dateWidth + 2, y + 7);
                }
            }
            y += 8;
        }
        if (e.option("rp") != null) {
            if (draw && e.has("rp", on)) {
                // rpc: in the colour the sender picked; rpb: with a tinted background; rpe: with the sender's emoji pattern.
                boolean senderColour = e.has("rpc", on);
                int replyLine = senderColour ? avatarColor(3) : color(out ? Theme.key_chat_outReplyLine : Theme.key_chat_inReplyLine);
                int replyName = senderColour ? avatarColor(3) : color(out ? Theme.key_chat_outReplyNameText : Theme.key_chat_inReplyNameText);
                if (e.option("rpb") == null || e.has("rpb", on)) {
                    fillRect(canvas, x, y, x + inner, y + 16, 4, ColorUtils.setAlphaComponent(replyLine, 0x26));
                }
                fillRect(canvas, x, y, x + 2, y + 16, 1, replyLine);
                bar(canvas, x + 5, y + 3.5f, inner * 0.4f, 3.4f, replyName);
                bar(canvas, x + 5, y + 9.5f, inner * 0.65f, 3f, textBar);
                if (e.has("rpe", on)) {
                    int pattern = ColorUtils.setAlphaComponent(replyLine, 0x80);
                    text(canvas, "✦", x + inner - 4, y + 7, 5f, pattern, false, Paint.Align.CENTER);
                    text(canvas, "✦", x + inner - 11, y + 13.5f, 4f, pattern, false, Paint.Align.CENTER);
                    text(canvas, "✦", x + inner - 16, y + 6, 3.4f, pattern, false, Paint.Align.CENTER);
                }
            }
            if (draw) {
                markIf(e, "rp", x - 2, y - 2, x + inner + 2, y + 18);
                markIf(e, "rpc", x - 2, y - 2, x + inner + 2, y + 18);
                markIf(e, "rpb", x - 2, y - 2, x + inner + 2, y + 18);
                markIf(e, "rpe", x + inner - 20, y - 1, x + inner + 1, y + 17);
            }
            y += 19;
        }
        if (e.option("img") != null) {
            float h = e.number("ih", on, 46);
            if (draw && e.has("img", on)) {
                fillRect(canvas, x - 3, y - 2, x + inner + 3, y + h, 6, ColorUtils.blendARGB(color(out ? Theme.key_chat_outBubble : Theme.key_chat_inBubble), textColor, 0.16f));
                icon(canvas, R.drawable.msg_photos, x + inner / 2, y + h / 2 - 1, 16, ColorUtils.setAlphaComponent(textColor, 0x80));
                if (e.has("blur", on)) {
                    fillRect(canvas, x - 3, y - 2, x + inner + 3, y + h, 6, ColorUtils.setAlphaComponent(textColor, 0x40));
                }
            }
            if (draw) {
                markIf(e, "img", x - 4, y - 3, x + inner + 4, y + h + 1);
                markIf(e, "blur", x - 4, y - 3, x + inner + 4, y + h + 1);
            }
            y += h + 4;
        }
        if (e.option("voice") != null) {
            if (draw && e.has("voice", on)) {
                int loader = color(out ? Theme.key_chat_outLoader : Theme.key_chat_inLoader);
                circle(canvas, x + 7, y + 7, 7, loader);
                path.reset();
                path.moveTo(u(x + 5.2f), u(y + 4));
                path.lineTo(u(x + 10), u(y + 7));
                path.lineTo(u(x + 5.2f), u(y + 10));
                path.close();
                fill.setColor(0xFFFFFFFF);
                canvas.drawPath(path, fill);
                int wave = color(out ? Theme.key_chat_outVoiceSeekbarFill : Theme.key_chat_inVoiceSeekbarFill);
                for (int i = 0; i < 14; i++) {
                    float h = 2 + ((i * 7 + 3) % 9);
                    fillRect(canvas, x + 18 + i * 3.2f, y + 7 - h / 2, x + 19.6f + i * 3.2f, y + 7 + h / 2, 0.8f, wave);
                }
                if (e.has("speed", on)) {
                    text(canvas, e.value("speed", on, "2x"), x + inner - 1, y + 13, 5.5f, timeColor, true, Paint.Align.RIGHT);
                }
            }
            if (draw) {
                markIf(e, "voice", x - 2, y - 2, x + inner + 2, y + 16);
                markIf(e, "speed", x + inner - 12, y + 7, x + inner + 2, y + 15);
            }
            y += 16;
        }
        if (e.option("file") != null) {
            if (draw && e.has("file", on)) {
                int loader = color(out ? Theme.key_chat_outLoader : Theme.key_chat_inLoader);
                circle(canvas, x + 8, y + 8, 8, loader);
                icon(canvas, R.drawable.msg_download, x + 8, y + 8, 9, 0xFFFFFFFF);
                bar(canvas, x + 20, y + 3, inner * 0.5f, 3.6f, textBar);
                bar(canvas, x + 20, y + 9.5f, inner * 0.3f, 3f, ColorUtils.setAlphaComponent(timeColor, 0xAA));
            }
            if (draw) {
                markIf(e, "file", x - 2, y - 2, x + inner + 2, y + 18);
            }
            y += 19;
        }
        int lines = Math.round(e.number("l", on, bare || e.option("img") == null && e.option("voice") == null && e.option("file") == null ? 1 : 0));
        float size = e.number("fs", on, 1f);
        if (lines > 0) {
            float lineHeight = 3.6f * size;
            float step = 6.5f * size;
            if (draw) {
                for (int i = 0; i < lines; i++) {
                    float w = inner * (i == lines - 1 && lines > 1 ? 0.55f : 0.9f);
                    if (e.has("spoil", on)) {
                        for (int d = 0; d < w; d += 2) {
                            circle(canvas, x + d + 1, y + i * step + lineHeight / 2 + ((d % 4 == 0) ? -0.6f : 0.6f), 0.55f, textColor);
                        }
                    } else {
                        bar(canvas, x, y + i * step, w, lineHeight, e.has("link", on) && i == 0 ? color(Theme.key_chat_messageLinkIn) : textBar);
                    }
                }
                if (e.marked("fs") || e.marked("l") || e.marked("spoil") || e.marked("link")) {
                    mark(x - 2, y - 2, x + inner + 2, y + (lines - 1) * step + lineHeight + 2, true);
                }
            }
            y += (lines - 1) * step + lineHeight + 4;
        }
        if (e.option("tr") != null) {
            if (draw && e.has("tr", on)) {
                icon(canvas, R.drawable.msg_translate, x + 3, y + 2, 7, accent);
                bar(canvas, x + 8, y + 0.4f, inner * 0.6f, 3.2f, ColorUtils.setAlphaComponent(accent, 0xB0));
            }
            if (draw) {
                markIf(e, "tr", x - 2, y - 2, x + inner + 2, y + 6);
            }
            y += 7;
        }
        if (e.option("lnk") != null) {
            if (draw && e.has("lnk", on)) {
                int previewLine = color(out ? Theme.key_chat_outPreviewLine : Theme.key_chat_inPreviewLine);
                fillRect(canvas, x, y, x + inner, y + 22, 4, ColorUtils.setAlphaComponent(previewLine, 0x22));
                fillRect(canvas, x, y, x + 2, y + 22, 1, previewLine);
                bar(canvas, x + 5, y + 4, inner * 0.35f, 3.4f, previewLine);
                bar(canvas, x + 5, y + 10, inner * 0.5f, 3f, textBar);
                bar(canvas, x + 5, y + 15.5f, inner * 0.4f, 3f, textBar);
                fillRect(canvas, x + inner - 15, y + 4, x + inner - 3, y + 16, 3, ColorUtils.setAlphaComponent(previewLine, 0x55));
            }
            if (draw) {
                markIf(e, "lnk", x - 2, y - 2, x + inner + 2, y + 24);
            }
            y += 25;
        }
        // The meta row: message id on the left, then marks, edited, time and ticks on the right.
        boolean time = bare || e.option("t") != null;
        boolean ticks = out && (bare || e.option("k") != null);
        boolean meta = time || ticks || e.option("e") != null || e.option("id") != null
                || e.option("dm") != null || e.option("em") != null || e.option("pin") != null || e.option("views") != null;
        if (meta) {
            float right = left + width - pad;
            float base = y + 5;
            if (ticks) {
                boolean shown = bare || e.has("k", on);
                if (draw && shown) {
                    int check = color(Theme.key_chat_outSentCheckRead);
                    checkMark(canvas, right - 5.5f, base - 2.2f, 2.4f, check, 0.9f);
                    checkMark(canvas, right - 2.6f, base - 2.2f, 2.4f, check, 0.9f);
                }
                if (draw && !bare) {
                    markIf(e, "k", right - 10, base - 6, right + 1, base + 1.5f);
                }
                right -= 11;
            }
            if (time) {
                boolean shown = bare || e.has("t", on);
                String value = bare ? "12:30" : e.value("t", on, "12:30");
                float w = textWidth(value, 5.6f);
                if (draw && shown) {
                    text(canvas, value, right, base, 5.6f, timeColor, false, Paint.Align.RIGHT);
                }
                if (draw && !bare) {
                    markIf(e, "t", right - w - 1.5f, base - 6, right + 1.5f, base + 1.5f);
                }
                right -= w + 2.5f;
            }
            String[] marks = {"e", "ew", "em", "dm", "pin", "views"};
            for (String name : marks) {
                if (e.option(name) == null) {
                    continue;
                }
                boolean shown = e.has(name, on);
                float w = "views".equals(name) ? 13 : "ew".equals(name) ? 14 : 7;
                if (draw && shown) {
                    switch (name) {
                        case "e":
                            icon(canvas, R.drawable.msg_edit, right - 3, base - 2, 6.5f, timeColor);
                            break;
                        case "ew":
                            // The word "edited", drawn as a short line like the other text.
                            bar(canvas, right - 14, base - 4.2f, 14, 3f, timeColor);
                            break;
                        case "em":
                            text(canvas, "✏️", right, base, 5.6f, timeColor, false, Paint.Align.RIGHT);
                            break;
                        case "dm":
                            text(canvas, "🧹", right, base, 5.6f, timeColor, false, Paint.Align.RIGHT);
                            break;
                        case "pin":
                            icon(canvas, R.drawable.msg_pin, right - 3, base - 2, 6.5f, timeColor);
                            break;
                        case "views":
                            icon(canvas, R.drawable.msg_views, right - 10, base - 2, 6.5f, timeColor);
                            text(canvas, "12", right, base, 5.2f, timeColor, false, Paint.Align.RIGHT);
                            break;
                    }
                }
                if (draw) {
                    markIf(e, name, right - w - 1, base - 6.5f, right + 1, base + 1.5f);
                }
                right -= w + 2;
            }
            if (e.option("id") != null) {
                boolean shown = e.has("id", on);
                String value = e.value("id", on, "#1042");
                float w = textWidth(value, 5.2f);
                if (draw && shown) {
                    text(canvas, value, x, base, 5.2f, timeColor, false, Paint.Align.LEFT);
                }
                if (draw) {
                    markIf(e, "id", x - 1.5f, base - 6, x + w + 1.5f, base + 1.5f);
                }
            }
            y += 7;
        }
        if (e.option("r") != null) {
            if (draw && e.has("r", on)) {
                int reaction = color(out ? Theme.key_chat_outReactionButtonBackground : Theme.key_chat_inReactionButtonBackground);
                fillRect(canvas, x - 1, y, x + 21, y + 10, 5, ColorUtils.setAlphaComponent(reaction, 0x40));
                text(canvas, "👍", x + 1.5f, y + 7.6f, 6f, textColor, false, Paint.Align.LEFT);
                text(canvas, "2", x + 11.5f, y + 7.3f, 5.6f, reaction, true, Paint.Align.LEFT);
            }
            if (draw) {
                markIf(e, "r", x - 3, y - 2, x + 23, y + 12);
            }
            y += 12;
        }
        return y - top + pad - 2;
    }

    private float drawService(Canvas canvas, InfoScene.Element e, float y) {
        float width = W * e.number("w", on, 0.42f);
        float left = (W - width) / 2;
        if (e.self.shown(on)) {
            fillRect(canvas, left, y, left + width, y + 11, 5.5f, color(Theme.key_chat_serviceBackground));
            String value = e.value("t", on, null);
            int serviceText = color(Theme.key_chat_serviceText);
            if (value != null) {
                text(canvas, value, W / 2, y + 7.8f, 5.6f, serviceText, true, Paint.Align.CENTER);
            } else {
                bar(canvas, left + 6, y + 3.8f, width - 12, 3.2f, ColorUtils.setAlphaComponent(serviceText, 0xB0));
            }
        }
        markIf(e.self, left, y, left + width, y + 11);
        return y + 11;
    }

    private float drawSticker(Canvas canvas, InfoScene.Element e, float y) {
        boolean out = e.option("out") != null;
        float size = e.number("s", on, 46);
        float left = out ? W - 6 - size : 6;
        if (e.self.shown(on)) {
            text(canvas, e.value("e", on, "🐱"), left + size / 2, y + size * 0.86f, size * 0.86f, 0xFF000000, false, Paint.Align.CENTER);
            if (e.option("t") == null || e.has("t", on)) {
                float pillW = 20;
                fillRect(canvas, left + size - pillW, y + size + 1, left + size, y + size + 10, 4.5f, color(Theme.key_chat_mediaTimeBackground));
                text(canvas, "12:30", left + size - pillW / 2, y + size + 7.6f, 5f, 0xFFFFFFFF, false, Paint.Align.CENTER);
            }
        }
        markIf(e.self, left, y, left + size, y + size + 10);
        if (e.valueChanges("s")) {
            mark(left, y, left + size, y + size + 10, true);
        }
        return y + size + 10;
    }

    private float drawRound(Canvas canvas, InfoScene.Element e, float y) {
        float size = e.number("s", on, 56);
        boolean out = e.option("out") != null;
        float left = out ? W - 6 - size : 6;
        if (e.self.shown(on)) {
            circle(canvas, left + size / 2, y + size / 2, size / 2, ColorUtils.blendARGB(color(Theme.key_chat_inBubble), 0xFF000000, 0.25f));
            icon(canvas, R.drawable.msg_videocall, left + size / 2, y + size / 2, size * 0.35f, 0xCCFFFFFF);
        }
        markIf(e.self, left, y, left + size, y + size);
        if (e.valueChanges("s")) {
            mark(left, y, left + size, y + size, true);
        }
        return y + size;
    }

    private void drawGoDown(Canvas canvas, InfoScene.Element e, float bottom) {
        float cx = W - 16;
        float cy = bottom - 14;
        if (e.self.shown(on)) {
            circle(canvas, cx, cy, 9, color(Theme.key_chat_goDownButton));
            line.setColor(color(Theme.key_chat_messagePanelIcons));
            line.setStrokeWidth(u(1.4f));
            canvas.drawLine(u(cx - 3.5f), u(cy - 1.5f), u(cx), u(cy + 2), line);
            canvas.drawLine(u(cx), u(cy + 2), u(cx + 3.5f), u(cy - 1.5f), line);
        }
        markIf(e.self, cx - 10, cy - 10, cx + 10, cy + 10);
    }

    private void drawInput(Canvas canvas, InfoScene.Element e) {
        float top = inputBottom - 26;
        if (!e.self.shown(on)) {
            markIf(e.self, 0, top, W, inputBottom);
            return;
        }
        if (e.option("pill") != null && e.has("pill", on)) {
            fillRect(canvas, 3, top + 2, W - 3, inputBottom - 2, 11, color(Theme.key_chat_messagePanelBackground));
        } else {
            fillRect(canvas, 0, top, W, inputBottom, 0, color(Theme.key_chat_messagePanelBackground));
        }
        markIf(e, "pill", 1, top, W - 1, inputBottom);
        int iconColor = color(Theme.key_chat_messagePanelIcons);
        float y = top + 13;
        boolean bare = e.bare;
        float left = 6;
        if (e.option("sendas") != null) {
            // The photo of the channel or account the message is sent as.
            if (e.has("sendas", on)) {
                circle(canvas, left + 6, y, 6.5f, avatarColor(4));
            }
            markIf(e, "sendas", left - 2, y - 8, left + 14, y + 8);
            left += 17;
        }
        if (bare || e.option("emo") != null) {
            boolean shown = bare || e.has("emo", on);
            if (shown) {
                icon(canvas, R.drawable.input_smile, left + 6, y, 12, iconColor);
            }
            markIf(e, "emo", left - 1, y - 8, left + 13, y + 8);
            left += 17;
        }
        float right = W - 6;
        ArrayList<InfoScene.Part> rightIcons = new ArrayList<>();
        if (bare) {
            rightIcons.add(new InfoScene.Part("mic", null, InfoScene.BOTH, false));
            rightIcons.add(new InfoScene.Part("att", null, InfoScene.BOTH, false));
        } else {
            for (int i = e.options.size() - 1; i >= 0; i--) {
                InfoScene.Part part = e.options.get(i);
                if (!"emo".equals(part.name) && !"txt".equals(part.name) && !"ph".equals(part.name) && !"pill".equals(part.name) && iconRes(part.name) != 0) {
                    rightIcons.add(part);
                }
            }
        }
        for (InfoScene.Part part : rightIcons) {
            int res = iconRes(part.name);
            boolean send = "send".equals(part.name);
            if (part.shown(on)) {
                if (send) {
                    circle(canvas, right - 6.5f, y, 7.5f, color(Theme.key_chat_messagePanelSend));
                    icon(canvas, res, right - 6.5f, y, 9, 0xFFFFFFFF);
                } else {
                    icon(canvas, res, right - 6.5f, y, 12, iconColor);
                }
            }
            if (part.marked()) {
                mark(right - 14, y - 8, right + 1, y + 8, part.shown(on));
            }
            right -= 17;
        }
        boolean typed = e.has("txt", on);
        bar(canvas, left, y - 1.8f, Math.max(10, (right - left) * (typed ? 0.7f : 0.45f)), 3.6f,
                typed ? ColorUtils.setAlphaComponent(color(Theme.key_chat_messagePanelText), 0xB0) : color(Theme.key_chat_messagePanelHint));
        markIf(e, "txt", left - 2, y - 6, right, y + 6);
        markIf(e.self, 0, top, W, inputBottom);
    }

    private void drawPopupMenu(Canvas canvas, InfoScene.Element e, float top, float bottom) {
        boolean shown = e.self.shown(on);
        int count = 0;
        for (InfoScene.Part part : e.options) {
            if (!"react".equals(part.name) && !"glass".equals(part.name)) {
                count++;
            }
        }
        boolean reactions = e.option("react") != null;
        boolean glass = e.option("glass") != null && e.has("glass", on);
        int menuColor = color(Theme.key_actionBarDefaultSubmenuBackground);
        if (glass) {
            menuColor = ColorUtils.setAlphaComponent(menuColor, 0xA8);
        }
        float itemH = 15;
        float width = 92;
        float left = W - 8 - width;
        float y = top;
        if (shown) {
            fill.setColor(0x33000000);
            canvas.drawRect(0, 0, getWidth(), getHeight(), fill);
        }
        if (reactions) {
            if (shown && e.has("react", on)) {
                fillRect(canvas, left, y, left + width, y + 15, 7.5f, menuColor);
                if (glass) {
                    outline(canvas, left, y, left + width, y + 15, 7.5f);
                }
                String[] faces = {"👍", "❤️", "😂", "🔥", "😮"};
                for (int i = 0; i < faces.length; i++) {
                    text(canvas, faces[i], left + 10 + i * 17, y + 10.6f, 7.5f, 0xFF000000, false, Paint.Align.CENTER);
                }
            }
            markIf(e, "react", left - 1, y - 1, left + width + 1, y + 16);
            y += 18;
        }
        float menuHeight = count * itemH + 6;
        if (shown) {
            fillRect(canvas, left, y, left + width, y + menuHeight, 7, menuColor);
            if (glass) {
                outline(canvas, left, y, left + width, y + menuHeight, 7);
            }
        }
        markIf(e, "glass", left - 2, top - 2, left + width + 2, y + menuHeight + 2);
        int itemIcon = color(Theme.key_actionBarDefaultSubmenuItemIcon);
        int itemText = ColorUtils.setAlphaComponent(color(Theme.key_actionBarDefaultSubmenuItem), 0xA0);
        float iy = y + 3;
        int index = 0;
        for (InfoScene.Part part : e.options) {
            if ("react".equals(part.name) || "glass".equals(part.name)) {
                continue;
            }
            if (shown && part.shown(on)) {
                int res = iconRes(part.name);
                if ("sep".equals(part.name)) {
                    fillRect(canvas, left, iy + 6.5f, left + width, iy + 8.5f, 0, ColorUtils.setAlphaComponent(itemText, 0x30));
                } else {
                    if (res != 0) {
                        icon(canvas, res, left + 10, iy + itemH / 2, 9, itemIcon);
                    }
                    bar(canvas, left + 21, iy + itemH / 2 - 1.7f, 30 + ((index * 13) % 24), 3.4f, itemText);
                }
            }
            if (part.marked()) {
                mark(left + 1, iy, left + width - 1, iy + itemH, part.shown(on));
            }
            iy += itemH;
            index++;
        }
        markIf(e.self, left, y, left + width, y + menuHeight);
    }

    // ======================================================================
    // Chat list
    // ======================================================================

    private void drawList(Canvas canvas) {
        canvas.drawColor(color(Theme.key_windowBackgroundWhite));
        float y = 0;
        float bottom = H;
        int rowIndex = 0;
        for (InfoScene.Element e : scene.elements) {
            if ("nav".equals(e.name())) {
                bottom = H - 22;
            }
        }
        for (InfoScene.Element e : scene.elements) {
            switch (e.name()) {
                case "hdr":
                    if (e.self.shown(on)) {
                        drawListHeader(canvas, e);
                    }
                    markIf(e.self, 0, 0, W, 28);
                    y = 28;
                    break;
                case "search":
                    if (e.self.shown(on)) {
                        fillRect(canvas, 0, y, W, y + 18, 0, color(Theme.key_actionBarDefault));
                        fillRect(canvas, 6, y + 3, W - 6, y + 15, 6, ColorUtils.setAlphaComponent(color(Theme.key_actionBarDefaultTitle), 0x22));
                        icon(canvas, R.drawable.msg_search, 14, y + 9, 8, color(Theme.key_actionBarDefaultSubtitle));
                    }
                    markIf(e.self, 0, y, W, y + 18);
                    y += 18;
                    break;
                case "tabs":
                    if (!e.has("bottom", on)) {
                        drawTabs(canvas, e, y);
                        y += 15;
                    } else {
                        drawTabs(canvas, e, bottom - 15);
                        bottom -= 15;
                    }
                    break;
                case "stories":
                    if (e.self.shown(on)) {
                        fillRect(canvas, 0, y, W, y + 28, 0, color(Theme.key_actionBarDefault));
                        for (int i = 0; i < 5; i++) {
                            float cx = 16 + i * 29;
                            ring(canvas, cx, y + 12, 9.5f, accent, 1.3f);
                            circle(canvas, cx, y + 12, 7.6f, avatarColor(i));
                            bar(canvas, cx - 7, y + 23, 14, 2.6f, color(Theme.key_actionBarDefaultSubtitle));
                        }
                    }
                    markIf(e.self, 0, y, W, y + 28);
                    y += 28;
                    break;
                case "row":
                case "arch":
                case "saved": {
                    int count = Math.round(e.number("n", on, 1));
                    for (int i = 0; i < count; i++) {
                        drawChatRow(canvas, e, y, rowIndex++, i == 0);
                        y += 27;
                    }
                    break;
                }
                case "banner":
                    if (e.self.shown(on)) {
                        fillRect(canvas, 6, y + 3, W - 6, y + 21, 6, ColorUtils.setAlphaComponent(accent, 0x22));
                        icon(canvas, iconRes(e.value("i", on, "info")), 15, y + 12, 9, accent);
                        bar(canvas, 24, y + 8, 60, 3.4f, accent);
                        bar(canvas, 24, y + 13.5f, 90, 3, ColorUtils.setAlphaComponent(color(Theme.key_windowBackgroundWhiteGrayText2), 0xAA));
                    }
                    markIf(e.self, 6, y + 3, W - 6, y + 21);
                    y += 24;
                    break;
            }
        }
        for (InfoScene.Element e : scene.elements) {
            if ("fab".equals(e.name())) {
                float cx = W - 20;
                float cy = bottom - 18;
                if (e.self.shown(on)) {
                    if (e.option("sq") != null && e.has("sq", on)) {
                        fillRect(canvas, cx - 11, cy - 11, cx + 11, cy + 11, 6, color(Theme.key_chats_actionBackground));
                    } else {
                        circle(canvas, cx, cy, 11, color(Theme.key_chats_actionBackground));
                    }
                    icon(canvas, R.drawable.msg_edit, cx, cy, 11, color(Theme.key_chats_actionIcon));
                }
                markIf(e.self, cx - 12, cy - 12, cx + 12, cy + 12);
                markIf(e, "sq", cx - 13, cy - 13, cx + 13, cy + 13);
                if (e.option("cam") != null) {
                    if (e.has("cam", on)) {
                        circle(canvas, cx, cy - 25, 8, color(Theme.key_windowBackgroundWhite));
                        ring(canvas, cx, cy - 25, 8, color(Theme.key_divider), 0.8f);
                        icon(canvas, R.drawable.msg_camera, cx, cy - 25, 9, color(Theme.key_windowBackgroundWhiteGrayIcon));
                    }
                    markIf(e, "cam", cx - 10, cy - 35, cx + 10, cy - 15);
                }
            } else if ("nav".equals(e.name())) {
                drawBottomNav(canvas, e);
            }
        }
    }

    private void drawListHeader(Canvas canvas, InfoScene.Element e) {
        fillRect(canvas, 0, 0, W, 28, 0, color(Theme.key_actionBarDefault));
        int iconColor = color(Theme.key_actionBarDefaultIcon);
        float x = 8;
        if (e.has("back", on)) {
            icon(canvas, R.drawable.ic_ab_back, 13, 14, 12, iconColor);
            x = 26;
        } else if (!e.has("nomenu", on)) {
            line.setColor(iconColor);
            line.setStrokeWidth(u(1.3f));
            for (int i = 0; i < 3; i++) {
                canvas.drawLine(u(8), u(10 + i * 4), u(17), u(10 + i * 4), line);
            }
            x = 26;
        }
        markIf(e, "nomenu", 4, 6, 21, 22);
        if (e.option("snow") != null && e.has("snow", on)) {
            // Falling snowflakes over the top bar.
            float[][] flakes = {{34, 5}, {58, 22}, {77, 9}, {96, 19}, {118, 4}, {131, 15}, {150, 24}, {163, 8}, {46, 13}, {108, 25}};
            for (float[] flake : flakes) {
                circle(canvas, flake[0], flake[1], 1.1f, 0xEEFFFFFF);
            }
        }
        markIf(e, "snow", 24, 1, W - 1, 27);
        if (e.option("compact") != null && e.has("compact", on)) {
            // The folder tabs sit in the top bar instead of the title.
            int active = color(Theme.key_actionBarDefaultTitle);
            int inactive = color(Theme.key_actionBarDefaultSubtitle);
            for (int i = 0; i < 3; i++) {
                float cx = x + 14 + i * 32;
                bar(canvas, cx - 11, 12.2f, 22, 3.6f, i == 0 ? active : inactive);
                if (i == 0) {
                    fillRect(canvas, cx - 12, 24.5f, cx + 12, 27, 1.2f, color(Theme.key_actionBarTabLine));
                }
            }
            markIf(e, "compact", x - 2, 4, x + 96, 27);
            icon(canvas, R.drawable.msg_search, W - 10, 14, 11, iconColor);
            return;
        }
        markIf(e, "compact", x - 2, 4, x + 96, 27);
        String title = e.value("t", on, "MZGram");
        if (e.option("c") != null && e.has("c", on)) {
            x = W / 2 - textWidth(title, 8.5f) / 2;
        }
        text(canvas, title, x, 17.2f, 8.5f, color(Theme.key_actionBarDefaultTitle), true, Paint.Align.LEFT);
        markIf(e, "t", x - 2, 7, x + textWidth(title, 8.5f) + 2, 21);
        markIf(e, "c", x - 2, 7, x + textWidth(title, 8.5f) + 2, 21);
        if (e.option("es") != null) {
            // Your emoji status after the title.
            float sx = x + textWidth(title, 8.5f) + 7;
            if (e.has("es", on)) {
                text(canvas, "⭐", sx, 17.4f, 7f, iconColor, false, Paint.Align.CENTER);
            }
            markIf(e, "es", sx - 6, 7, sx + 6, 21);
        }
        float right = W - 10;
        boolean any = false;
        for (InfoScene.Part part : e.options) {
            int res = iconRes(part.name);
            if (res == 0 || "back".equals(part.name)) {
                continue;
            }
            any = true;
            if (part.shown(on)) {
                icon(canvas, res, right, 14, 11, iconColor);
            }
            if (part.marked()) {
                mark(right - 7, 7, right + 7, 21, part.shown(on));
            }
            right -= 16;
        }
        if (!any) {
            icon(canvas, R.drawable.msg_search, right, 14, 11, iconColor);
        }
    }

    private void drawTabs(Canvas canvas, InfoScene.Element e, float y) {
        if (!e.self.shown(on)) {
            markIf(e.self, 0, y, W, y + 15);
            return;
        }
        int count = Math.round(e.number("n", on, 3));
        boolean bottomTabs = e.has("bottom", on);
        fillRect(canvas, 0, y, W, y + 15, 0, bottomTabs ? color(Theme.key_windowBackgroundWhite) : color(Theme.key_actionBarDefault));
        // The "All chats" tab takes the first place; when it is hidden the place stays empty.
        boolean allOption = e.option("all") != null;
        boolean allShown = allOption && e.has("all", on);
        int slots = count + (allOption ? 1 : 0);
        float chip = (W - 8) / slots;
        int active = color(bottomTabs ? Theme.key_windowBackgroundWhiteBlackText : Theme.key_actionBarDefaultTitle);
        int inactive = color(bottomTabs ? Theme.key_windowBackgroundWhiteGrayText2 : Theme.key_actionBarDefaultSubtitle);
        int first = allOption && !allShown ? 1 : 0;
        if (allOption) {
            markIf(e, "all", 4, y, 4 + chip, y + 15);
        }
        for (int i = first; i < slots; i++) {
            float cx = 4 + chip * i + chip / 2;
            int c = i == first ? active : inactive;
            if (allOption && i == 0) {
                icon(canvas, R.drawable.tabs_chats_24, cx, y + 7, 8, c);
            } else if (e.has("ic", on)) {
                icon(canvas, R.drawable.msg_folders, cx, y + 7, 8, c);
            } else {
                bar(canvas, cx - chip * 0.28f, y + 5.5f, chip * 0.56f, 3.4f, c);
            }
            if (e.has("cnt", on) && i < 2) {
                circle(canvas, cx + chip * 0.28f + 4, y + 7.2f, 3.4f, i == 0 ? accent : inactive);
            }
            if (i == first) {
                fillRect(canvas, cx - chip * 0.32f, y + 12.6f, cx + chip * 0.32f, y + 15, 1.2f, color(Theme.key_actionBarTabLine));
            }
        }
        markIf(e, "ic", 2, y, W - 2, y + 15);
        markIf(e, "cnt", 2, y, W - 2, y + 15);
        markIf(e, "bottom", 0, y, W, y + 15);
        markIf(e.self, 0, y, W, y + 15);
    }

    private void drawChatRow(Canvas canvas, InfoScene.Element e, float y, int index, boolean first) {
        boolean shown = e.self.shown(on);
        boolean archive = "arch".equals(e.name());
        boolean saved = "saved".equals(e.name());
        float cy = y + 13.5f;
        if (shown) {
            if (e.has("pinbg", on)) {
                fillRect(canvas, 0, y, W, y + 27, 0, color(Theme.key_chats_pinnedOverlay));
            }
            if (archive) {
                circle(canvas, 17, cy, 10, color(Theme.key_avatar_backgroundArchived));
                icon(canvas, R.drawable.msg_archive, 17, cy, 11, 0xFFFFFFFF);
            } else if (saved) {
                circle(canvas, 17, cy, 10, color(Theme.key_avatar_backgroundSaved));
                icon(canvas, R.drawable.msg_saved, 17, cy, 11, 0xFFFFFFFF);
            } else if (e.option("rad") != null) {
                // Avatar corners: 10 is a circle, 0 is a square.
                float radius = Math.max(0, Math.min(10, e.number("rad", on, 10)));
                fillRect(canvas, 7, cy - 10, 27, cy + 10, radius, avatarColor(index));
            } else {
                circle(canvas, 17, cy, 10, avatarColor(index));
            }
            if (e.has("story", on)) {
                ring(canvas, 17, cy, 12.2f, accent, 1.2f);
            }
            if (e.has("online", on)) {
                circle(canvas, 24, cy + 7, 3.6f, color(Theme.key_windowBackgroundWhite));
                circle(canvas, 24, cy + 7, 2.6f, color(Theme.key_chats_onlineCircle));
            }
            if (e.has("sel", on)) {
                circle(canvas, 24, cy + 7, 4, accent);
                checkMark(canvas, 24, cy + 7, 2.2f, 0xFFFFFFFF, 1f);
            }
            float nameWidth = 38 + (index * 11) % 20;
            float nameX = 33;
            if (e.has("secret", on)) {
                icon(canvas, R.drawable.msg_secret, nameX + 3, y + 8.5f, 7, color(Theme.key_chats_secretName));
                nameX += 8;
            }
            bar(canvas, nameX, y + 6.5f, nameWidth, 4, color(e.has("secret", on) ? Theme.key_chats_secretName : Theme.key_chats_name));
            float after = nameX + nameWidth + 3;
            if (e.has("ver", on)) {
                circle(canvas, after + 3, y + 8.5f, 3, color(Theme.key_chats_verifiedBackground));
                after += 8;
            }
            if (e.has("mute", on)) {
                icon(canvas, R.drawable.msg_mute, after + 3, y + 8.5f, 6.5f, color(Theme.key_chats_date));
            }
            int dateColor = color(Theme.key_chats_date);
            float right = W - 6;
            if (!e.has("not", on)) {
                text(canvas, "12:30", right, y + 11, 5.6f, dateColor, false, Paint.Align.RIGHT);
                if (e.has("ticks", on)) {
                    float tx = right - textWidth("12:30", 5.6f) - 6;
                    checkMark(canvas, tx - 1.5f, y + 8.8f, 2.2f, color(Theme.key_chats_sentReadCheck), 0.85f);
                    checkMark(canvas, tx + 1.2f, y + 8.8f, 2.2f, color(Theme.key_chats_sentReadCheck), 0.85f);
                }
            }
            float msgX = 33;
            if (e.has("draft", on)) {
                bar(canvas, msgX, y + 16.5f, 14, 3.3f, color(Theme.key_chats_draft));
                msgX += 17;
            }
            if (e.has("media", on)) {
                fillRect(canvas, msgX, y + 15, msgX + 6.5f, y + 21.5f, 1.5f, ColorUtils.setAlphaComponent(color(Theme.key_chats_message), 0x66));
                msgX += 9;
            }
            if (e.has("mini", on)) {
                // A small photo of who wrote the last message in a group.
                circle(canvas, msgX + 3, y + 18.2f, 3.2f, avatarColor(index + 3));
                msgX += 8.5f;
            }
            int messageColor = e.has("typing", on) ? color(Theme.key_chats_actionMessage) : ColorUtils.setAlphaComponent(color(Theme.key_chats_message), 0xAA);
            int lines = Math.round(e.number("l", on, 1));
            bar(canvas, msgX, y + 16.5f, Math.min(78, W - 22 - msgX), 3.3f, messageColor);
            if (lines > 1) {
                bar(canvas, 33, y + 21.5f, 50, 3f, messageColor);
            }
            if (e.has("badge", on) || e.bare && !archive && first && index == 0) {
                int badge = color(e.has("mute", on) ? Theme.key_chats_unreadCounterMuted : Theme.key_chats_unreadCounter);
                circle(canvas, W - 11, y + 18.5f, 4.8f, badge);
                text(canvas, e.value("badge", on, "3"), W - 11, y + 20.5f, 5.4f, color(Theme.key_chats_unreadCounterText), true, Paint.Align.CENTER);
            } else if (e.has("pin", on)) {
                icon(canvas, R.drawable.msg_pin, W - 11, y + 18.5f, 7.5f, color(Theme.key_chats_pinnedIcon));
            }
            if (e.has("open", on)) {
                // The button that opens the bot's mini app.
                fillRect(canvas, W - 30, y + 14, W - 6, y + 23, 4.5f, accent);
                bar(canvas, W - 25, y + 17, 14, 3f, 0xFFFFFFFF);
            }
            if (e.has("mention", on)) {
                circle(canvas, W - 22, y + 18.5f, 4.8f, color(Theme.key_chats_unreadCounter));
                text(canvas, "@", W - 22, y + 20.5f, 5.4f, color(Theme.key_chats_unreadCounterText), true, Paint.Align.CENTER);
            }
            fillRect(canvas, 33, y + 26.6f, W, y + 27, 0, color(Theme.key_divider));
        }
        if (first) {
            markIf(e.self, 0, y, W, y + 27);
            markIf(e, "story", 4, cy - 13.5f, 30, cy + 13.5f);
            markIf(e, "online", 19, cy + 2, 29, cy + 12);
            markIf(e, "sel", 18, cy + 1, 30, cy + 13);
            markIf(e, "mute", 72, y + 3, 96, y + 14);
            markIf(e, "ver", 72, y + 3, 96, y + 14);
            markIf(e, "secret", 31, y + 3, 44, y + 14);
            markIf(e, "not", W - 24, y + 4, W - 4, y + 13);
            markIf(e, "ticks", W - 34, y + 4, W - 4, y + 13);
            markIf(e, "draft", 31, y + 14, 50, y + 22);
            markIf(e, "media", 31, y + 13, 50, y + 23);
            markIf(e, "typing", 31, y + 14, W - 20, y + 22);
            markIf(e, "badge", W - 18, y + 12, W - 4, y + 25);
            markIf(e, "pin", W - 18, y + 12, W - 4, y + 25);
            markIf(e, "mention", W - 29, y + 12, W - 15, y + 25);
            markIf(e, "open", W - 32, y + 12, W - 4, y + 25);
            markIf(e, "rad", 5, cy - 12, 29, cy + 12);
            markIf(e, "mini", 31, y + 13, 44, y + 23.5f);
            markIf(e, "pinbg", 0, y, W, y + 27);
            markIf(e, "l", 31, y + 14, W - 20, y + 26);
        }
    }

    private void drawBottomNav(Canvas canvas, InfoScene.Element e) {
        float top = H - 22;
        if (!e.self.shown(on)) {
            markIf(e.self, 0, top, W, H);
            return;
        }
        boolean ios = e.option("ios") != null && e.has("ios", on);
        fillRect(canvas, 0, top, W, H, 0, ios ? ColorUtils.setAlphaComponent(color(Theme.key_windowBackgroundWhite), 0xC8) : color(Theme.key_windowBackgroundWhite));
        fillRect(canvas, 0, top, W, top + 0.6f, 0, color(Theme.key_divider));
        int[] res = {R.drawable.tabs_chats_24, R.drawable.tabs_contacts_24, R.drawable.tabs_calls_24, R.drawable.msg_settings};
        int count = Math.round(e.number("n", on, 4));
        int active = Math.round(e.number("act", on, 0));
        float cell = W / count;
        for (int i = 0; i < count; i++) {
            float cx = cell * i + cell / 2;
            boolean isActive = i == active;
            if (isActive && !ios) {
                fillRect(canvas, cx - 11, top + 3, cx + 11, top + 14, 5.5f, ColorUtils.setAlphaComponent(accent, 0x26));
            }
            icon(canvas, res[i % res.length], cx, top + 8.5f, 10, isActive ? accent : color(Theme.key_windowBackgroundWhiteGrayIcon));
            if (!e.has("nolbl", on)) {
                bar(canvas, cx - 7, top + 16.5f, 14, 2.6f, isActive ? accent : color(Theme.key_windowBackgroundWhiteGrayText2));
            }
        }
        markIf(e, "nolbl", 0, top + 14, W, H);
        markIf(e, "ios", 0, top, W, H);
        markIf(e.self, 0, top, W, H);
    }

    // ======================================================================
    // Profile
    // ======================================================================

    private void drawProfile(Canvas canvas) {
        canvas.drawColor(color(Theme.key_windowBackgroundGray));
        float y = 0;
        for (InfoScene.Element e : scene.elements) {
            switch (e.name()) {
                case "phdr": {
                    float h = 72;
                    if (e.self.shown(on)) {
                        fillRect(canvas, 0, 0, W, h, 0, color(Theme.key_actionBarDefault));
                        icon(canvas, R.drawable.ic_ab_back, 11, 12, 11, color(Theme.key_actionBarDefaultIcon));
                        circle(canvas, W / 2, 28, 16, avatarColor(0));
                        if (e.has("story", on)) {
                            ring(canvas, W / 2, 28, 18.5f, accent, 1.4f);
                        }
                        bar(canvas, W / 2 - 24, 50, 48, 4.6f, color(Theme.key_actionBarDefaultTitle));
                        if (!e.has("nost", on)) {
                            bar(canvas, W / 2 - 15, 58.5f, 30, 3.2f, color(Theme.key_actionBarDefaultSubtitle));
                        }
                    }
                    markIf(e, "story", W / 2 - 21, 7, W / 2 + 21, 49);
                    markIf(e, "nost", W / 2 - 18, 56, W / 2 + 18, 64);
                    markIf(e.self, 0, 0, W, h);
                    y = h;
                    break;
                }
                case "pbtn": {
                    float top = y + 5;
                    if (e.self.shown(on)) {
                        int count = Math.max(1, e.options.size() == 0 ? 3 : e.options.size());
                        float cell = (W - 12 - (count - 1) * 4) / count;
                        for (int i = 0; i < count; i++) {
                            float left = 6 + i * (cell + 4);
                            InfoScene.Part part = e.options.size() > i ? e.options.get(i) : null;
                            if (part != null && !part.shown(on)) {
                                if (part.marked()) {
                                    mark(left, top, left + cell, top + 22, false);
                                }
                                continue;
                            }
                            fillRect(canvas, left, top, left + cell, top + 22, 6, color(Theme.key_windowBackgroundWhite));
                            int res = part == null ? R.drawable.msg_message : iconRes(part.name);
                            icon(canvas, res == 0 ? R.drawable.msg_message : res, left + cell / 2, top + 8.5f, 9, accent);
                            bar(canvas, left + cell / 2 - 8, top + 15.5f, 16, 2.6f, accent);
                            if (part != null && part.marked()) {
                                mark(left, top, left + cell, top + 22, true);
                            }
                        }
                    }
                    markIf(e.self, 6, top, W - 6, top + 22);
                    y = top + 22;
                    break;
                }
                case "prow":
                case "pcard": {
                    float top = y + ("pcard".equals(e.name()) ? 6 : 0);
                    boolean shown = e.self.shown(on);
                    float h = "pcard".equals(e.name()) ? e.number("h", on, 30) : 22;
                    if (shown) {
                        fillRect(canvas, 0, top, W, top + h, 0, color(Theme.key_windowBackgroundWhite));
                        int res = iconRes(e.value("i", on, "info"));
                        if (res != 0) {
                            icon(canvas, res, 12, top + h / 2, 9, color(Theme.key_windowBackgroundWhiteGrayIcon));
                        }
                        String value = e.value("t", on, null);
                        if (value != null) {
                            text(canvas, value, 26, top + 9.5f, 6.4f, color(Theme.key_windowBackgroundWhiteBlackText), false, Paint.Align.LEFT);
                        } else {
                            bar(canvas, 26, top + 5.5f, 50, 3.8f, ColorUtils.setAlphaComponent(color(Theme.key_windowBackgroundWhiteBlackText), 0x99));
                        }
                        bar(canvas, 26, top + 13.5f, 30, 2.8f, color(Theme.key_windowBackgroundWhiteGrayText2));
                        if (e.has("music", on)) {
                            circle(canvas, W - 16, top + h / 2, 7, accent);
                            icon(canvas, R.drawable.msg_filled_data_music, W - 16, top + h / 2, 8, 0xFFFFFFFF);
                        }
                        fillRect(canvas, 26, top + h - 0.5f, W, top + h, 0, color(Theme.key_divider));
                    }
                    markIf(e.self, 0, top, W, top + h);
                    y = top + h;
                    break;
                }
            }
        }
    }

    // ======================================================================
    // Side menu
    // ======================================================================

    private void drawDrawer(Canvas canvas) {
        canvas.drawColor(color(Theme.key_windowBackgroundWhite));
        // The chat list behind the menu.
        for (int i = 0; i < 6; i++) {
            float y = 30 + i * 27;
            circle(canvas, 128, y + 13, 9, ColorUtils.setAlphaComponent(avatarColor(i), 0x66));
            bar(canvas, 140, y + 8, 30, 3.5f, ColorUtils.setAlphaComponent(color(Theme.key_chats_name), 0x40));
        }
        fill.setColor(0x55000000);
        canvas.drawRect(0, 0, getWidth(), getHeight(), fill);
        float width = 112;
        fillRect(canvas, 0, 0, width, H, 0, color(Theme.key_chats_menuBackground));
        fillRect(canvas, 0, 0, width, 52, 0, color(Theme.key_chats_menuTopBackground));
        circle(canvas, 18, 20, 10, avatarColor(0));
        bar(canvas, 9, 37, 44, 4, color(Theme.key_chats_menuName));
        bar(canvas, 9, 44, 30, 3, color(Theme.key_chats_menuPhone));
        float y = 58;
        for (InfoScene.Element e : scene.elements) {
            if (!"drawer".equals(e.name())) {
                continue;
            }
            int index = 0;
            for (InfoScene.Part part : e.options) {
                if ("sep".equals(part.name)) {
                    if (part.shown(on)) {
                        fillRect(canvas, 0, y + 3, width, y + 3.6f, 0, color(Theme.key_divider));
                    }
                    y += 7;
                    continue;
                }
                if (part.shown(on)) {
                    int res = iconRes(part.name);
                    if (res != 0) {
                        icon(canvas, res, 12, y + 7.5f, 9, color(Theme.key_chats_menuItemIcon));
                    }
                    bar(canvas, 26, y + 5.8f, 34 + ((index * 9) % 22), 3.4f, ColorUtils.setAlphaComponent(color(Theme.key_chats_menuItemText), 0xB0));
                }
                if (part.marked()) {
                    mark(2, y, width - 2, y + 15, part.shown(on));
                }
                y += 15;
                index++;
            }
        }
    }

    // ======================================================================
    // Notifications
    // ======================================================================

    private void drawNotifications(Canvas canvas) {
        canvas.drawColor(0xFF2B2E33);
        text(canvas, "12:30", 8, 10, 6, 0xFFE8EAED, true, Paint.Align.LEFT);
        float y = 16;
        for (InfoScene.Element e : scene.elements) {
            if (!"ntf".equals(e.name())) {
                continue;
            }
            int count = Math.round(e.number("n", on, 1));
            for (int i = 0; i < count; i++) {
                y = drawNotification(canvas, e, y, i) + 5;
            }
        }
    }

    private float drawNotification(Canvas canvas, InfoScene.Element e, float y, int index) {
        boolean shown = e.self.shown(on);
        boolean actions = e.has("act", on);
        float h = 40 + (actions ? 12 : 0);
        int card = 0xFFF1F3F4;
        int textColor = 0xFF202124;
        int gray = 0xFF5F6368;
        if (shown) {
            fillRect(canvas, 6, y, W - 6, y + h, 9, card);
            circle(canvas, 14, y + 8, 3.2f, accent);
            text(canvas, "MZGram", 20, y + 10, 5.2f, gray, false, Paint.Align.LEFT);
            boolean hidden = e.has("hide", on);
            if (!e.has("noav", on)) {
                circle(canvas, 20, y + 25, 8, hidden ? 0xFFBDC1C6 : avatarColor(index));
            }
            if (hidden) {
                icon(canvas, R.drawable.msg_secret, 20, y + 25, 8, 0xFFFFFFFF);
                bar(canvas, 33, y + 20, 34, 3.6f, ColorUtils.setAlphaComponent(textColor, 0x99));
                bar(canvas, 33, y + 27, 58, 3.2f, ColorUtils.setAlphaComponent(gray, 0x99));
            } else {
                bar(canvas, 33, y + 20, 44, 3.6f, ColorUtils.setAlphaComponent(textColor, 0xCC));
                bar(canvas, 33, y + 27, 80, 3.2f, ColorUtils.setAlphaComponent(gray, 0xAA));
            }
            if (e.has("img", on)) {
                fillRect(canvas, W - 28, y + 17, W - 12, y + 33, 3, 0xFFBDC1C6);
            }
            if (actions) {
                bar(canvas, 33, y + h - 9, 20, 3.4f, accent);
                bar(canvas, 62, y + h - 9, 28, 3.4f, accent);
            }
        }
        markIf(e.self, 6, y, W - 6, y + h);
        markIf(e, "act", 30, y + h - 13, 94, y + h - 3);
        markIf(e, "hide", 10, y + 15, W - 10, y + 33);
        markIf(e, "img", W - 30, y + 15, W - 10, y + 35);
        markIf(e, "noav", 10, y + 15, 30, y + 35);
        return y + h;
    }

    // ======================================================================
    // Settings list
    // ======================================================================

    private void drawSettings(Canvas canvas) {
        canvas.drawColor(color(Theme.key_windowBackgroundGray));
        fillRect(canvas, 0, 0, W, 26, 0, color(Theme.key_actionBarDefault));
        icon(canvas, R.drawable.ic_ab_back, 11, 13, 11, color(Theme.key_actionBarDefaultIcon));
        bar(canvas, 24, 11, 46, 4.4f, color(Theme.key_actionBarDefaultTitle));
        InfoScene.Element sect = null;
        for (InfoScene.Element e : scene.elements) {
            if ("sect".equals(e.name())) {
                sect = e;
            }
        }
        // 0 no lines between rows, 1 a thin line, 2 every row is its own piece.
        int divider = sect == null ? 1 : Math.round(sect.number("div", on, 1));
        float radius = sect == null ? 0 : sect.number("r", on, 0);
        boolean headerOutside = sect == null || sect.option("sep") == null || sect.has("sep", on);
        int white = color(Theme.key_windowBackgroundWhite);

        // First pass: where each section card begins and ends.
        ArrayList<float[]> cards = new ArrayList<>();
        float y = 32;
        float start = -1;
        float firstHeader = -1;
        for (InfoScene.Element e : scene.elements) {
            switch (e.name()) {
                case "shdr":
                    if (start >= 0) {
                        cards.add(new float[]{start, y});
                        start = -1;
                    }
                    if (firstHeader < 0) {
                        firstHeader = y;
                    }
                    if (!headerOutside) {
                        start = y;
                    }
                    y += 12;
                    break;
                case "srow":
                    if (start < 0) {
                        start = y;
                    }
                    y += e.has("sub", on) ? 24 : 19;
                    break;
                case "sgap":
                    if (start >= 0) {
                        cards.add(new float[]{start, y});
                        start = -1;
                    }
                    y += 8;
                    break;
            }
        }
        if (start >= 0) {
            cards.add(new float[]{start, y});
        }
        if (sect != null && divider != 2) {
            for (float[] card : cards) {
                fillRect(canvas, 6, card[0], W - 6, card[1], radius, white);
            }
        }
        if (sect != null && !cards.isEmpty()) {
            float[] card = cards.get(0);
            markIf(sect, "r", 3, card[0] - 3, 30, card[0] + 13);
            markIf(sect, "div", 6, card[0], W - 6, card[1]);
            if (firstHeader >= 0) {
                markIf(sect, "sep", 6, firstHeader, W - 6, firstHeader + 12);
            }
        }

        y = 32;
        int index = 0;
        for (InfoScene.Element e : scene.elements) {
            switch (e.name()) {
                case "shdr":
                    if (e.self.shown(on)) {
                        bar(canvas, 12, y + 4, 40, 3.4f, accent);
                    }
                    markIf(e.self, 6, y, W - 6, y + 12);
                    y += 12;
                    break;
                case "srow": {
                    boolean shown = e.self.shown(on);
                    float h = e.has("sub", on) ? 24 : 19;
                    if (shown) {
                        if (sect == null) {
                            fillRect(canvas, 6, y, W - 6, y + h, 0, white);
                        } else if (divider == 2) {
                            fillRect(canvas, 6, y + 0.8f, W - 6, y + h - 0.8f, Math.min(Math.max(radius, 2), 4), white);
                        }
                        float x = 14;
                        int res = iconRes(e.value("i", on, ""));
                        if (res != 0) {
                            fillRect(canvas, 11, y + h / 2 - 5.5f, 22, y + h / 2 + 5.5f, 3.5f, avatarColor(index));
                            icon(canvas, res, 16.5f, y + h / 2, 7.5f, 0xFFFFFFFF);
                            x = 28;
                        }
                        String title = e.value("t", on, null);
                        if (title != null) {
                            text(canvas, title, x, y + (e.has("sub", on) ? 9.5f : 12), 6.2f, color(Theme.key_windowBackgroundWhiteBlackText), false, Paint.Align.LEFT);
                        } else {
                            bar(canvas, x, y + (e.has("sub", on) ? 6 : 7.8f), 54, 3.6f, ColorUtils.setAlphaComponent(color(Theme.key_windowBackgroundWhiteBlackText), 0x99));
                        }
                        if (e.has("info", on)) {
                            float ix = x + 61;
                            float iy = y + (e.has("sub", on) ? 7.8f : 9.6f);
                            int gray = color(Theme.key_windowBackgroundWhiteGrayIcon);
                            ring(canvas, ix, iy, 3.4f, gray, 0.7f);
                            circle(canvas, ix, iy - 1.5f, 0.5f, gray);
                            fillRect(canvas, ix - 0.35f, iy - 0.4f, ix + 0.35f, iy + 1.9f, 0.3f, gray);
                        }
                        if (e.has("sub", on)) {
                            bar(canvas, x, y + 14.5f, 70, 2.8f, color(Theme.key_windowBackgroundWhiteGrayText2));
                        }
                        if (e.option("sw") != null) {
                            boolean checked = e.has("sw", on) && e.value("sw", on, "1").equals("1");
                            drawSwitch(canvas, W - 22, y + h / 2, checked);
                        } else if (e.option("val") != null) {
                            String value = e.value("val", on, null);
                            if (value != null && !value.isEmpty()) {
                                text(canvas, value, W - 12, y + h / 2 + 2.2f, 5.8f, accent, false, Paint.Align.RIGHT);
                            } else {
                                bar(canvas, W - 34, y + h / 2 - 1.6f, 22, 3.2f, accent);
                            }
                        }
                        if (divider == 1) {
                            fillRect(canvas, x, y + h - 0.5f, W - 6, y + h, 0, color(Theme.key_divider));
                        }
                    }
                    markIf(e.self, 6, y, W - 6, y + h);
                    markIf(e, "sw", W - 34, y + 2, W - 9, y + h - 2);
                    markIf(e, "val", W - 44, y + 2, W - 9, y + h - 2);
                    markIf(e, "sub", 26, y + 12, W - 30, y + h - 2);
                    if (e.option("info") != null) {
                        float iy = y + (e.has("sub", on) ? 7.8f : 9.6f);
                        markIf(e, "info", e.value("i", on, "").isEmpty() ? 70 : 84, iy - 5, e.value("i", on, "").isEmpty() ? 80 : 94, iy + 5);
                    }
                    y += h;
                    index++;
                    break;
                }
                case "sgap":
                    y += 8;
                    break;
            }
        }
    }

    private void drawSwitch(Canvas canvas, float cx, float cy, boolean checked) {
        int track = color(checked ? Theme.key_switchTrackChecked : Theme.key_switchTrack);
        fillRect(canvas, cx - 8, cy - 4.5f, cx + 8, cy + 4.5f, 4.5f, track);
        circle(canvas, checked ? cx + 3.6f : cx - 3.6f, cy, 3.4f, 0xFFFFFFFF);
    }

    // ======================================================================
    // Media viewer
    // ======================================================================

    private void drawMedia(Canvas canvas) {
        canvas.drawColor(0xFF000000);
        for (InfoScene.Element e : scene.elements) {
            switch (e.name()) {
                case "photo": {
                    float top = 34;
                    float bottom = 150;
                    if (e.self.shown(on)) {
                        fillRect(canvas, 0, top, W, bottom, 0, 0xFF3C4043);
                        icon(canvas, e.has("video", on) ? R.drawable.msg_videocall : R.drawable.msg_photos, W / 2, (top + bottom) / 2, 30, 0x66FFFFFF);
                    }
                    markIf(e.self, 0, top, W, bottom);
                    break;
                }
                case "mtop":
                    if (e.self.shown(on)) {
                        icon(canvas, R.drawable.ic_ab_back, 11, 14, 11, 0xFFFFFFFF);
                        bar(canvas, 24, 9, 40, 4, 0xDDFFFFFF);
                        bar(canvas, 24, 16, 26, 3, 0x99FFFFFF);
                        float right = W - 10;
                        for (InfoScene.Part part : e.options) {
                            int res = iconRes(part.name);
                            if (res == 0) {
                                continue;
                            }
                            if (part.shown(on)) {
                                icon(canvas, res, right, 14, 10, 0xFFFFFFFF);
                            }
                            if (part.marked()) {
                                mark(right - 7, 7, right + 7, 21, part.shown(on));
                            }
                            right -= 16;
                        }
                    }
                    break;
                case "ctrl": {
                    float top = H - 34;
                    if (e.self.shown(on)) {
                        fillRect(canvas, 8, top, W - 8, top + 2, 1, 0x66FFFFFF);
                        fillRect(canvas, 8, top, W * 0.45f, top + 2, 1, 0xFFFFFFFF);
                        circle(canvas, W * 0.45f, top + 1, 2.6f, 0xFFFFFFFF);
                        float x = 14;
                        for (InfoScene.Part part : e.options) {
                            boolean shown = part.shown(on);
                            float w = 16;
                            if ("speed".equals(part.name)) {
                                String value = part.value == null ? "2x" : part.value;
                                w = textWidth(value, 6.5f) + 6;
                                if (shown) {
                                    text(canvas, value, x - 4, top + 19, 6.5f, 0xFFFFFFFF, true, Paint.Align.LEFT);
                                }
                            } else {
                                int res = iconRes(part.name);
                                if (shown && res != 0) {
                                    icon(canvas, res, x + 2, top + 17, 10, 0xFFFFFFFF);
                                }
                            }
                            if (part.marked()) {
                                mark(x - 6, top + 9, x - 6 + w + 2, top + 25, shown);
                            }
                            x += w + 6;
                        }
                    }
                    markIf(e.self, 0, top - 4, W, H);
                    break;
                }
            }
        }
    }

    // ======================================================================
    // A big icon, for settings that have no place on screen
    // ======================================================================

    private void drawCaption(Canvas canvas) {
        canvas.drawColor(color(Theme.key_windowBackgroundGray));
        for (InfoScene.Element e : scene.elements) {
            if (!"cap".equals(e.name()) || !e.self.shown(on)) {
                continue;
            }
            float cx = W / 2;
            float cy = H / 2 - 12;
            circle(canvas, cx, cy, 36, ColorUtils.setAlphaComponent(accent, 0x26));
            int res = iconRes(e.value("i", on, "info"));
            icon(canvas, res == 0 ? R.drawable.msg_info : res, cx, cy, 34, accent);
            if (e.has("x", on)) {
                line.setColor(color(Theme.key_windowBackgroundGray));
                line.setStrokeWidth(u(6));
                canvas.drawLine(u(cx - 22), u(cy - 22), u(cx + 22), u(cy + 22), line);
                line.setColor(accent);
                line.setStrokeWidth(u(2.6f));
                canvas.drawLine(u(cx - 22), u(cy - 22), u(cx + 22), u(cy + 22), line);
            }
            String value = e.value("t", on, null);
            if (value != null) {
                text(canvas, value, cx, cy + 58, 12, color(Theme.key_windowBackgroundWhiteBlackText), true, Paint.Align.CENTER);
            } else {
                bar(canvas, cx - 34, cy + 50, 68, 4.2f, ColorUtils.setAlphaComponent(color(Theme.key_windowBackgroundWhiteBlackText), 0x55));
                bar(canvas, cx - 22, cy + 58, 44, 3.4f, ColorUtils.setAlphaComponent(color(Theme.key_windowBackgroundWhiteGrayText2), 0x88));
            }
        }
    }

    // ======================================================================
    // Highlight rings
    // ======================================================================

    private void markIf(InfoScene.Part part, float l, float t, float r, float b) {
        if (part != null && part.marked()) {
            mark(l, t, r, b, part.shown(on));
        }
    }

    private void markIf(InfoScene.Element e, String option, float l, float t, float r, float b) {
        InfoScene.Part part = e.option(option);
        if (part != null && part.marked()) {
            mark(l, t, r, b, part.shown(on));
        }
    }

    private void mark(float l, float t, float r, float b, boolean shown) {
        rings.add(new RectF(l, t, r, b));
        ringShown.add(shown);
    }

    /** The colour of the circles around what a setting changes. */
    private static final int MARKER = 0xFFFF9F0A;

    private void drawRings(Canvas canvas) {
        for (int i = 0; i < rings.size(); i++) {
            RectF box = rings.get(i);
            boolean shown = ringShown.get(i);
            rect.set(u(box.left - 2.5f), u(box.top - 2.5f), u(box.right + 2.5f), u(box.bottom + 2.5f));
            if (shown) {
                ringFill.setColor(ColorUtils.setAlphaComponent(MARKER, 0x26));
                canvas.drawRoundRect(rect, u(5), u(5), ringFill);
                ringLine.setPathEffect(null);
            } else {
                ringLine.setPathEffect(new DashPathEffect(new float[]{u(3), u(2.5f)}, 0));
            }
            // A dark outline under the orange line keeps the circle visible on any colour, also on blue bubbles.
            ringLine.setColor(0x99000000);
            ringLine.setStrokeWidth(u(2.8f));
            canvas.drawRoundRect(rect, u(5), u(5), ringLine);
            ringLine.setColor(MARKER);
            ringLine.setStrokeWidth(u(1.5f));
            canvas.drawRoundRect(rect, u(5), u(5), ringLine);
        }
    }

    // ======================================================================
    // Drawing helpers, all in grid units
    // ======================================================================

    private float u(float value) {
        return value * s;
    }

    private int color(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    private int accentOn(int background) {
        return ColorUtils.calculateLuminance(background) > 0.6f ? accent : 0xFFFFFFFF;
    }

    private int avatarColor(int index) {
        int[] keys = {Theme.key_avatar_backgroundBlue, Theme.key_avatar_backgroundGreen, Theme.key_avatar_backgroundOrange,
                Theme.key_avatar_backgroundViolet, Theme.key_avatar_backgroundCyan, Theme.key_avatar_backgroundPink, Theme.key_avatar_backgroundRed};
        return color(keys[Math.abs(index) % keys.length]);
    }

    private void fillRect(Canvas canvas, float l, float t, float r, float b, float radius, int c) {
        fill.setColor(c);
        rect.set(u(l), u(t), u(r), u(b));
        if (radius <= 0) {
            canvas.drawRect(rect, fill);
        } else {
            canvas.drawRoundRect(rect, u(radius), u(radius), fill);
        }
    }

    private void bar(Canvas canvas, float x, float y, float w, float h, int c) {
        fillRect(canvas, x, y, x + w, y + h, h / 2, c);
    }

    private void circle(Canvas canvas, float cx, float cy, float r, int c) {
        fill.setColor(c);
        canvas.drawCircle(u(cx), u(cy), u(r), fill);
    }

    private void ring(Canvas canvas, float cx, float cy, float r, int c, float width) {
        line.setColor(c);
        line.setStrokeWidth(u(width));
        canvas.drawCircle(u(cx), u(cy), u(r), line);
    }

    /** The thin light edge around frosted glass. */
    private void outline(Canvas canvas, float l, float t, float r, float b, float radius) {
        line.setColor(0x80FFFFFF);
        line.setStrokeWidth(u(0.7f));
        rect.set(u(l), u(t), u(r), u(b));
        canvas.drawRoundRect(rect, u(radius), u(radius), line);
    }

    private void checkMark(Canvas canvas, float cx, float cy, float size, int c, float width) {
        line.setColor(c);
        line.setStrokeWidth(u(width));
        path.reset();
        path.moveTo(u(cx - size), u(cy));
        path.lineTo(u(cx - size * 0.3f), u(cy + size * 0.7f));
        path.lineTo(u(cx + size), u(cy - size * 0.7f));
        canvas.drawPath(path, line);
    }

    private void icon(Canvas canvas, int res, float cx, float cy, float size, int c) {
        if (res == 0) {
            return;
        }
        Drawable drawable = icons.get(res);
        if (drawable == null) {
            Drawable loaded = ContextCompat.getDrawable(getContext(), res);
            if (loaded == null) {
                return;
            }
            drawable = loaded.mutate();
            icons.put(res, drawable);
        }
        drawable.setColorFilter(new PorterDuffColorFilter(c, PorterDuff.Mode.SRC_IN));
        int half = Math.round(u(size) / 2);
        int x = Math.round(u(cx));
        int y = Math.round(u(cy));
        drawable.setBounds(x - half, y - half, x + half, y + half);
        drawable.draw(canvas);
    }

    private void text(Canvas canvas, String value, float x, float baseline, float size, int c, boolean bold, Paint.Align align) {
        text.setTextSize(u(size));
        text.setColor(c);
        text.setTypeface(bold ? AndroidUtilities.bold() : null);
        text.setTextAlign(align);
        canvas.drawText(value, u(x), u(baseline), text);
    }

    private float textWidth(String value, float size) {
        text.setTextSize(u(size));
        text.setTypeface(null);
        return s == 0 ? 0 : text.measureText(value) / s;
    }

    /** Icons the scenes may name. All are already in the app, so the pictures add nothing to its size. */
    static int iconRes(String name) {
        if (name == null) {
            return 0;
        }
        switch (name) {
            case "back": return R.drawable.ic_ab_back;
            case "more": return R.drawable.ic_ab_other;
            case "search": return R.drawable.msg_search;
            case "ghost": return R.drawable.ghost;
            case "edit": return R.drawable.msg_edit;
            case "delete": return R.drawable.msg_delete;
            case "copy": return R.drawable.msg_copy;
            case "reply": return R.drawable.menu_reply;
            case "forward": return R.drawable.msg_forward;
            case "translate": return R.drawable.msg_translate;
            case "pin": return R.drawable.msg_pin;
            case "mute": return R.drawable.msg_mute;
            case "unmute": return R.drawable.msg_unmute;
            case "saved": return R.drawable.msg_saved;
            case "download": return R.drawable.msg_download;
            case "info": return R.drawable.msg_info;
            case "archive": return R.drawable.msg_archive;
            case "unarchive": return R.drawable.msg_unarchive;
            case "photos": return R.drawable.msg_photos;
            case "camera": return R.drawable.msg_camera;
            case "mic": return R.drawable.input_mic;
            case "att": return R.drawable.input_attach;
            case "emo": return R.drawable.input_smile;
            case "send": return R.drawable.msg_send;
            case "kbd": return R.drawable.input_keyboard;
            case "sched": return R.drawable.input_schedule;
            case "ai": return R.drawable.input_ai_star;
            case "aichat": return R.drawable.ai_chat;
            case "bot": return R.drawable.input_bot1;
            case "gift": return R.drawable.gift;
            case "settings": return R.drawable.msg_settings;
            case "bell": return R.drawable.msg_notifications;
            case "secret": return R.drawable.msg_secret;
            case "calls": return R.drawable.msg_calls;
            case "video": return R.drawable.msg_videocall;
            case "contacts": return R.drawable.msg_contacts;
            case "folders": return R.drawable.msg_folders;
            case "folderadd": return R.drawable.msg_addfolder;
            case "language": return R.drawable.msg_language;
            case "theme": return R.drawable.msg_theme;
            case "palette": return R.drawable.msg_palette;
            case "media": return R.drawable.msg_media;
            case "gif": return R.drawable.msg_gif;
            case "sticker": return R.drawable.msg_sticker;
            case "link": return R.drawable.msg_link;
            case "qr": return R.drawable.msg_qrcode;
            case "report": return R.drawable.msg_report;
            case "select": return R.drawable.msg_select;
            case "repeat": return R.drawable.msg_repeat;
            case "mention": return R.drawable.msg_mention;
            case "reactions": return R.drawable.msg_reactions;
            case "stats": return R.drawable.msg_stats;
            case "admins": return R.drawable.msg_admins;
            case "botmenu": return R.drawable.msg_bot;
            case "data": return R.drawable.msg2_data;
            case "policy": return R.drawable.msg_policy;
            case "help": return R.drawable.msg_help;
            case "clear": return R.drawable.msg_clear;
            case "seen": return R.drawable.msg_seen;
            case "message": return R.drawable.msg_message;
            case "customize": return R.drawable.msg_customize;
            case "list": return R.drawable.msg_list;
            case "openin": return R.drawable.msg_openin;
            case "share": return R.drawable.msg_share;
            case "shareout": return R.drawable.msg_shareout;
            case "discussion": return R.drawable.msg_discussion;
            case "channel": return R.drawable.msg_channel;
            case "groups": return R.drawable.msg_groups;
            case "retry": return R.drawable.msg_retry;
            case "speedicon": return R.drawable.msg_speed;
            case "location": return R.drawable.msg_location;
            case "block": return R.drawable.msg_block;
            case "spoiler": return R.drawable.msg_spoiler;
            case "calendar": return R.drawable.msg_calendar2;
            case "markunread": return R.drawable.msg_markunread;
            case "markread": return R.drawable.msg_markread;
            case "cancel": return R.drawable.msg_cancel;
            case "check": return R.drawable.msg_check;
            case "gallery": return R.drawable.msg_gallery;
            case "noise": return R.drawable.msg_noise_on;
            case "photoset": return R.drawable.msg_photo_settings;
            case "adduser": return R.drawable.msg_contact_add;
            case "addbot": return R.drawable.msg_addbot;
            case "premium": return R.drawable.msg_premium_badge;
            case "views": return R.drawable.msg_views;
            case "chats": return R.drawable.tabs_chats_24;
            case "music": return R.drawable.msg_filled_data_music;
            case "voice": return R.drawable.msg_filled_data_voice;
            case "files": return R.drawable.msg_filled_data_files;
            case "story": return R.drawable.msg_filled_stories;
            case "hd": return R.drawable.menu_quality_hd;
            case "phone": return R.drawable.menu_phone;
            case "battery": return R.drawable.msg2_battery;
            case "storage": return R.drawable.menu_storage_path;
            case "topic": return R.drawable.msg_topic_create;
            case "brightness": return R.drawable.msg_brightness_high;
            case "bubble": return R.drawable.msg_msgbubble3;
            case "hide": return R.drawable.msg_archive_hide;
            case "pip": return R.drawable.menu_video_pip;
            case "headphones": return R.drawable.msg_voice_headphones;
            case "username": return R.drawable.menu_username_set;
            case "sort": return R.drawable.menu_sort_date;
            case "quickreply": return R.drawable.menu_quickreply;
            case "birthday": return R.drawable.menu_birthday;
            case "wallet": return R.drawable.baseline_account_balance_wallet_24;
            default: return 0;
        }
    }
}
