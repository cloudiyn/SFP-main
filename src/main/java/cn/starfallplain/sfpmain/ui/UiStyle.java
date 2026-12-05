package cn.starfallplain.sfpmain.ui;

import cn.starfallplain.sfpmain.config.Messages;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * 界面视觉规范（2.17.2）。
 * <p>
 * 照着乾隆乐器（QLInstruments）的弹窗风格定的：标题用淡蓝加粗，正文用暖白，
 * 唯一的装饰线是暗青灰的粗横线，按钮分「主操作（淡蓝）」「次要（青灰）」「危险（浅珊瑚）」三档，
 * 不再混用金色/绿色/紫色这类撞色。所有文案先转纯文本再加色，避免和 messages.yml 里
 * 原有的配色叠在一起变成杂色。
 */
public final class UiStyle {

    /** 主色：标题、主操作按钮 */
    public static final String PRIMARY = "#afd2f4";
    /** 次要色：标签、返回、说明文字 */
    public static final String MUTED = "#abc2c4";
    /** 分隔线颜色 */
    public static final String DIVIDER = "#4b6267";
    /** 正文颜色 */
    public static final String BODY = "#ecf1eb";
    /** 危险操作（删除等） */
    public static final String DANGER = "#ffad9a";

    /** 分隔线本体（与乐器插件一致，20 个制表符） */
    public static final String RULE = "━━━━━━━━━━━━━━━━━━━━";

    private UiStyle() {
    }

    /** 弹窗/界面标题：淡蓝加粗 */
    public static String title(String text) {
        return "<" + PRIMARY + "><bold>" + plain(text);
    }

    /** 主操作按钮 */
    public static String primary(String text) {
        return "<" + PRIMARY + ">" + plain(text);
    }

    /** 次要按钮 / 标签 */
    public static String muted(String text) {
        return "<" + MUTED + ">" + plain(text);
    }

    /** 正文（说明、描述） */
    public static String body(String text) {
        return "<" + BODY + ">" + plain(text);
    }

    /** 危险操作按钮 */
    public static String danger(String text) {
        return "<" + DANGER + ">" + plain(text);
    }

    /** 装饰线（单独占一段正文） */
    public static String rule() {
        return "<" + DIVIDER + ">" + RULE;
    }

    /**
     * 去掉文本里原有的颜色/格式标签，只留纯文字。
     * <p>
     * 界面统一由本类重新上色，配置里写的旧配色不再沿用；占位符（如 {@code {row.name}}）会原样保留。
     */
    public static String plain(String text) {
        if (text == null) {
            return "";
        }
        return PlainTextComponentSerializer.plainText().serialize(Messages.deserialize(text));
    }
}
