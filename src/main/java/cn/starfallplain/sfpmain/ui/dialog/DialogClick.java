package cn.starfallplain.sfpmain.ui.dialog;

import org.bukkit.entity.Player;

import java.util.Map;

/**
 * 一次弹窗点击的上下文（DialogEngine 的 {@code ClickContext} 的本插件侧视图）。
 * <p>
 * 为什么要自己抽一层：DialogEngine 只以 jar 形式提供，本插件**不把它的 API 加进编译期依赖**
 * （见 {@link DialogEngineBridge} 的说明），所以不能直接引用 {@code ClickContext} 类型。
 * 桥接层把反射拿到的对象包装成本接口，业务代码只跟这层打交道。
 */
public interface DialogClick {

    /** 点按钮的玩家 */
    Player viewer();

    /** 被点按钮的 id（YAML 里 {@code buttons[].id}，没写就是空串） */
    String buttonId();

    /**
     * 被点按钮所在的 {@code for-each} 行数据。
     * <p>
     * 列表按钮点下来时这里是该行的字段（例如 {@code name}/{@code loc}）；
     * 不是列表里的按钮则为空表。
     */
    Map<String, String> row();

    /** 读取会话变量（{@code [open] id key=value} 传进来的值，或 {@code [set]} 写入的值） */
    String value(String key);

    /** 当前会话的全部变量（只读快照） */
    Map<String, String> values();

    /** 打开另一个弹窗，并带上初始变量 */
    void open(String dialogId, Map<String, String> extra);

    /** 重绘当前弹窗（分页等场景） */
    void refresh();

    /** 关闭弹窗 */
    void close();
}
