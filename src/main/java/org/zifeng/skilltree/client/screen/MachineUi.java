package org.zifeng.skilltree.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 2026-12-20 第四轮界面反馈：三套机器窗口（星能信标、技能点转换机、天劫试炼之门）
 * 共用的基础视觉组件。
 *
 * <p>设计方向：不再使用黑底 + 紫/蓝描边 + 多色发光按钮的堆叠风格，而是采用
 * 原版容器/普通整合包机器常见的浅灰石质窗口：中性灰面板、白色/深灰倒角、
 * 统一按钮高度与内边距；仅能量条/进度条和状态指示点使用少量冷青色或低饱和状态色。
 * 所有颜色集中在这里，后续三个界面修改只引用同一组常量。
 *
 * <p><b>26.1.2 适配</b>：{@code GuiGraphics} 改为 {@code GuiGraphicsExtractor}；
 * {@code drawString} 改为 {@code text(font, text, x, y, color, false)}；
 * 文字缩放使用 {@code gg.pose()}（{@code Matrix3x2fStack}）的
 * {@code pushMatrix/translate/scale/popMatrix}。几何与颜色常量与 1.21.1 完全一致。
 */
public final class MachineUi {
    /** 窗口主体：原版熔炉/箱子的浅灰石材色。 */
    public static final int WINDOW = 0xFFC6C6C6;
    public static final int WINDOW_HIGHLIGHT = 0xFFFFFFFF;
    public static final int WINDOW_SHADOW = 0xFF555555;
    public static final int WINDOW_OUTLINE = 0xFF2D2D2D;
    /** 标题栏：比主体略深，避免靠高饱和描边区分层级。 */
    public static final int HEADER = 0xFFB4B4B4;
    public static final int HEADER_LINE = 0xFF8A8A8A;
    /** 侧栏/分区：低对比度凹陷面板。 */
    public static final int SUBPANEL = 0xFFB8B8B8;
    public static final int SUBPANEL_SHADOW = 0xFF878787;
    public static final int SUBPANEL_LIGHT = 0xFFE4E4E4;
    /** 深色读数井（能量条/进度条）：仅为读数对比度，不做整黑大背景。 */
    public static final int WELL = 0xFF2C2C2C;
    public static final int WELL_SHADOW = 0xFF171717;
    public static final int WELL_LIGHT = 0xFF969696;
    /** 正文文字（浅色面板上）。 */
    public static final int TEXT = 0xFF333333;
    public static final int TEXT_MUTED = 0xFF626262;
    public static final int TEXT_VALUE = 0xFF202020;
    public static final int TEXT_LIGHT = 0xFFF1F1F1;
    /** 低饱和状态色，仅用于小状态点/少量告警。 */
    public static final int GOOD = 0xFF4F8A57;
    public static final int WARN = 0xFF9B7B3E;
    public static final int BAD = 0xFF9B4D47;
    public static final int ACCENT = 0xFF5E8C92;
    /** 按钮：默认、悬停、选中（低饱和青灰）、禁用。 */
    public static final int BTN_FILL = 0xFF8E8E8E;
    public static final int BTN_HI = 0xFFC8C8C8;
    public static final int BTN_LO = 0xFF555555;
    public static final int BTN_HOVER = 0xFF9E9E9E;
    public static final int BTN_HOVER_HI = 0xFFDCDCDC;
    public static final int BTN_HOVER_LO = 0xFF606060;
    public static final int BTN_SELECTED = 0xFF6F878A;
    public static final int BTN_SELECTED_HI = 0xFF9AB3B6;
    public static final int BTN_SELECTED_LO = 0xFF3F5558;
    public static final int BTN_DISABLED = 0xFFA7A7A7;
    public static final int BTN_DISABLED_HI = 0xFFC5C5C5;
    public static final int BTN_DISABLED_LO = 0xFF7A7A7A;

    private MachineUi() {
    }

    /** 绘制统一外框：阴影、深色外轮廓、石材主体、白色/深灰倒角和标题栏。 */
    public static void window(GuiGraphicsExtractor gg, int x, int y, int w, int h) {
        gg.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x70000000);
        gg.fill(x, y, x + w, y + h, WINDOW_OUTLINE);
        gg.fill(x + 1, y + 1, x + w - 1, y + h - 1, WINDOW);
        gg.fill(x + 1, y + 1, x + w - 1, y + 2, WINDOW_HIGHLIGHT);
        gg.fill(x + 1, y + 1, x + 2, y + h - 1, WINDOW_HIGHLIGHT);
        gg.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, WINDOW_SHADOW);
        gg.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, WINDOW_SHADOW);
        // 标题栏略深，底部两条细线模拟原版 GUI 的凹凸层次。
        gg.fill(x + 2, y + 2, x + w - 2, y + 19, HEADER);
        gg.fill(x + 2, y + 2, x + w - 2, y + 3, 0xFFD2D2D2);
        gg.fill(x + 2, y + 19, x + w - 2, y + 20, HEADER_LINE);
        gg.fill(x + 2, y + 20, x + w - 2, y + 21, 0xFFE2E2E2);
    }

    /** 标题栏居中标题。 */
    public static void title(GuiGraphicsExtractor gg, Font font, int x, int y, int w, String title) {
        drawCenteredFitted(gg, font, title, x + w / 2, y + 6, w - 28, TEXT);
    }

    /** 侧栏/分区使用的凹陷浅灰面板（带内阴影和右/下高光）。 */
    public static void subPanel(GuiGraphicsExtractor gg, int x, int y, int w, int h) {
        gg.fill(x, y, x + w, y + h, SUBPANEL);
        gg.fill(x, y, x + w, y + 1, SUBPANEL_SHADOW);
        gg.fill(x, y, x + 1, y + h, SUBPANEL_SHADOW);
        gg.fill(x, y + h - 1, x + w, y + h, SUBPANEL_LIGHT);
        gg.fill(x + w - 1, y, x + w, y + h, SUBPANEL_LIGHT);
    }

    /** 绘制深色读数井（用于能量/进度条）。 */
    public static void inset(GuiGraphicsExtractor gg, int x, int y, int w, int h) {
        gg.fill(x, y, x + w, y + h, WELL);
        gg.fill(x, y, x + w, y + 1, WELL_SHADOW);
        gg.fill(x, y, x + 1, y + h, WELL_SHADOW);
        gg.fill(x, y + h - 1, x + w, y + h, WELL_LIGHT);
        gg.fill(x + w - 1, y, x + w, y + h, WELL_LIGHT);
    }

    /**
     * 绘制一条填充分段。ratio 自动夹在 0..1；fillColor 为 ARGB。
     */
    public static void bar(GuiGraphicsExtractor gg, int x, int y, int w, int h, double ratio, int fillColor) {
        inset(gg, x, y, w, h);
        if (w <= 4 || h <= 4) {
            return;
        }
        double clamped = Math.max(0.0, Math.min(1.0, ratio));
        int fill = (int) Math.round((w - 4) * clamped);
        if (fill > 0) {
            gg.fill(x + 2, y + 2, x + 2 + fill, y + h - 2, fillColor);
            // 轻微顶部高光，避免荧光色平涂。
            gg.fill(x + 2, y + 2, x + 2 + fill, y + 3, 0x55FFFFFF);
        }
    }

    /**
     * 统一的凸起按钮。selected 使用低饱和青灰色，hovered 略亮，disabled 降对比。
     * 不绘制文字；调用方使用 {@link #buttonTextColor} 并通过绘制辅助方法写字。
     */
    public static void button(GuiGraphicsExtractor gg, int x, int y, int w, int h,
                              boolean hovered, boolean selected, boolean disabled) {
        int fill;
        int hi;
        int lo;
        int outline = WINDOW_OUTLINE;
        if (disabled) {
            fill = BTN_DISABLED;
            hi = BTN_DISABLED_HI;
            lo = BTN_DISABLED_LO;
            outline = 0xFF4A4A4A;
        } else if (selected) {
            fill = hovered ? 0xFF7B9396 : BTN_SELECTED;
            hi = hovered ? 0xFFA7BFC2 : BTN_SELECTED_HI;
            lo = BTN_SELECTED_LO;
            outline = 0xFF273D3F;
        } else {
            fill = hovered ? BTN_HOVER : BTN_FILL;
            hi = hovered ? BTN_HOVER_HI : BTN_HI;
            lo = hovered ? BTN_HOVER_LO : BTN_LO;
        }
        gg.fill(x, y, x + w, y + h, outline);
        gg.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        gg.fill(x + 1, y + 1, x + w - 1, y + 2, hi);
        gg.fill(x + 1, y + 1, x + 2, y + h - 1, hi);
        gg.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, lo);
        gg.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, lo);
    }

    public static int buttonTextColor(boolean selected, boolean disabled) {
        if (disabled) {
            return 0xFF6B6B6B;
        }
        return selected ? TEXT_LIGHT : TEXT;
    }

    /** 按钮/选框左侧状态点：小而克制的颜色提示，取代整块高饱和底色。 */
    public static void statusDot(GuiGraphicsExtractor gg, int x, int y, int color) {
        gg.fill(x - 1, y - 1, x + 7, y + 7, WINDOW_OUTLINE);
        gg.fill(x, y, x + 6, y + 6, color);
        gg.fill(x, y, x + 6, y + 1, 0x55FFFFFF);
    }

    public static boolean hovered(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    /** 左对齐；仅当文字超过 maxWidth 时等比缩放，绝不越界。 */
    public static void drawLeftFitted(GuiGraphicsExtractor gg, Font font, String text, int x, int y,
                                      int maxWidth, int color) {
        if (text == null) {
            return;
        }
        int textWidth = font.width(text);
        float scale = Math.min(1.0F, (float) Math.max(1, maxWidth) / Math.max(1, textWidth));
        if (scale < 0.99F) {
            gg.pose().pushMatrix();
            gg.pose().translate((float) x, (float) y);
            gg.pose().scale(scale, scale);
            gg.text(font, text, 0, 0, color, false);
            gg.pose().popMatrix();
        } else {
            gg.text(font, text, x, y, color, false);
        }
    }

    /** 居中；仅当文字超过 maxWidth 时等比缩放。 */
    public static void drawCenteredFitted(GuiGraphicsExtractor gg, Font font, String text, int centerX, int y,
                                          int maxWidth, int color) {
        if (text == null) {
            return;
        }
        int textWidth = font.width(text);
        float scale = Math.min(1.0F, (float) Math.max(1, maxWidth) / Math.max(1, textWidth));
        if (scale < 0.99F) {
            gg.pose().pushMatrix();
            gg.pose().translate((float) centerX, (float) y);
            gg.pose().scale(scale, scale);
            gg.text(font, text, -(textWidth / 2), 0, color, false);
            gg.pose().popMatrix();
        } else {
            gg.text(font, text, centerX - textWidth / 2, y, color, false);
        }
    }

    /** 右对齐；仅当文字超过 maxWidth 时等比缩放。 */
    public static void drawRightFitted(GuiGraphicsExtractor gg, Font font, String text, int rightX, int y,
                                       int maxWidth, int color) {
        if (text == null) {
            return;
        }
        int textWidth = font.width(text);
        float scale = Math.min(1.0F, (float) Math.max(1, maxWidth) / Math.max(1, textWidth));
        float drawWidth = textWidth * scale;
        gg.pose().pushMatrix();
        gg.pose().translate(rightX - drawWidth, (float) y);
        if (scale < 0.99F) {
            gg.pose().scale(scale, scale);
        }
        gg.text(font, text, 0, 0, color, false);
        gg.pose().popMatrix();
    }

    /**
     * 折行绘制，返回实际绘制行数；超过 maxLines 时停止，保证不溢出。
     * 有空格的文本尽量在空格处断行，中文等连续文本按字符断行；不显示省略号。
     */
    public static int drawWrapped(GuiGraphicsExtractor gg, Font font, String text, int x, int y,
                                  int maxWidth, int lineHeight, int maxLines, int color) {
        if (text == null || text.isEmpty() || maxLines <= 0) {
            return 0;
        }
        int lines = 0;
        int pos = 0;
        int lineY = y;
        while (pos < text.length() && lines < maxLines) {
            int end = pos;
            int lastSpace = -1;
            while (end < text.length()) {
                int cp = text.codePointAt(end);
                if (cp == '\n') {
                    break;
                }
                int next = end + Character.charCount(cp);
                if (font.width(text.substring(pos, next)) > maxWidth) {
                    break;
                }
                if (Character.isWhitespace(cp)) {
                    lastSpace = end;
                }
                end = next;
            }
            boolean newlineHere = end < text.length() && text.codePointAt(end) == '\n';
            int drawEnd = end;
            int nextPos = end;
            if (newlineHere) {
                nextPos = end + 1;
            } else if (end < text.length() && lastSpace > pos) {
                // Prefer breaking at the last space so English words are not split.
                drawEnd = lastSpace;
                nextPos = lastSpace + 1;
            } else if (end == pos) {
                // A single wide character (or an over-wide symbol) still needs to progress.
                drawEnd = pos + Character.charCount(text.codePointAt(pos));
                nextPos = drawEnd;
            }
            while (drawEnd > pos && Character.isWhitespace(text.charAt(drawEnd - 1))) {
                drawEnd--;
            }
            gg.text(font, text.substring(pos, drawEnd), x, lineY, color, false);
            lines++;
            lineY += lineHeight;
            pos = nextPos;
            while (pos < text.length() && text.charAt(pos) == ' ') {
                pos++;
            }
        }
        return lines;
    }
}
