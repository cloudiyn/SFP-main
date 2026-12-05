package cn.starfallplain.sfpmain.ui;

import cn.starfallplain.sfpmain.config.Messages;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * 界面视觉规范（2.18.1）。
 * <p>
 * 照着乾隆乐器（QLInstruments）游戏内那套深色面板改的：深蓝灰底、浅蓝灰正文、
 * 按功能给按钮分色 —— 绿色是「执行/确认」，紫色是「工具/编辑」，红色是「删除/危险」，
 * 青灰是「返回/翻页」。标题用最亮的浅蓝，说明用次级灰，分隔线压到最暗，
 * 避免所有按钮一个颜色、分不清主次。
 */
public final class UiStyle {

    /** 标题/高亮：最亮的浅蓝 */
    public static final String TITLE_COLOR = "#cfe6f2";
    /** 主操作/确认：绿色（对应乐器界面的「擦除 / 四分」这类选中态） */
    public static final String PRIMARY = "#79c07e";
    /** 工具/编辑类：紫色（对应左侧选中的工具按钮） */
    public static final String ACCENT = "#b48ead";
    /** 危险操作：红色（删除） */
    public static final String DANGER = "#e57373";
    /** 信息/传送类：浅蓝 */
    public static final String INFO = "#8fd0f0";
    /** 次要文字 / 返回 / 翻页：青灰 */
    public static final String MUTED = "#9fb3bf";
    /** 正文 */
    public static final String BODY = "#dbe6ec";
    /** 分隔线 */
    public static final String DIVIDER = "#3a4a56";

    /** 分隔线本体（与乐器插件一致） */
    public static final String RULE = "━━━━━━━━━━━━━━━━━━━━";

    private UiStyle() {
    }

    /** 弹窗/界面标题 */
    public static String title(String text) {
        return "<" + TITLE_COLOR + "><bold>" + plain(text);
    }

    /** 分区标题（乐器界面里「编辑工具 / 音长 / 力度」那种浅蓝灰小标题） */
    public static String section(String text) {
        return "<" + MUTED + "><bold>" + plain(text);
    }

    /** 主操作（确认、传送、执行） */
    public static String primary(String text) {
        return "<" + PRIMARY + ">" + plain(text);
    }

    /** 工具/编辑类操作 */
    public static String accent(String text) {
        return "<" + ACCENT + ">" + plain(text);
    }

    /** 信息类操作（传送列表、玩家传送） */
    public static String info(String text) {
        return "<" + INFO + ">" + plain(text);
    }

    /** 次要按钮 / 标签 / 返回 / 翻页 */
    public static String muted(String text) {
        return "<" + MUTED + ">" + plain(text);
    }

    /** 正文（说明、描述） */
    public static String body(String text) {
        return "<" + BODY + ">" + plain(text);
    }

    /** 危险操作（删除） */
    public static String danger(String text) {
        return "<" + DANGER + ">" + plain(text);
    }

    /** 按动作分类给按钮上色：传送类浅蓝、工具类紫、其余绿 */
    public static String action(String action, String text) {
        String a = action == null ? "" : action;
        if (a.startsWith("command:")) {
            return accent(text);
        }
        return switch (a) {
            case "home", "warp", "tpa", "rtp", "back" -> info(text);
            case "trashbin", "elytra", "toggle-ui" -> accent(text);
            default -> primary(text);
        };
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
