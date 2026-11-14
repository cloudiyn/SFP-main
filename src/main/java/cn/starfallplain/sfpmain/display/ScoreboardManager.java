package cn.starfallplain.sfpmain.display;

import cn.starfallplain.sfpmain.SfpMain;
import cn.starfallplain.sfpmain.config.ConfigManager;
import cn.starfallplain.sfpmain.config.module.DisplayConfig;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 右侧计分板信息栏。
 * <p>
 * 标题与每行内容来自 display.yml 的 scoreboard 段（每秒刷新）。每位玩家使用**独立**的
 * {@link Scoreboard} 实例，避免污染服务端主计分板；行内容用
 * {@link Score#customName(Component)} 直接承载（entry 只是内部 key，不显示）。
 * <p>
 * <b>2.16.7 性能修复：内容没变就不写回。</b>
 * Paper 的 {@code CraftScore#customName} 会把 Adventure 组件转成原版组件后走
 * {@code Objects.equals(新组件, 旧组件)} 比较，而 {@code AdventureComponent#equals}
 * 内部是**一次深度序列化**（{@code WrapperAwareSerializer.serialize}，牵动整条
 * {@code com.mojang.serialization} 编码链）；{@code Score#setScore} 在目标记分项
 * displayAutoUpdate 打开时也会做同样的比较。此前每次刷新对每位玩家、每行都无条件
 * {@code setScore + customName}，玩家一多就把主线程顶住（线程转储里卡死在
 * {@code CraftScore.customName}）。
 * <p>
 * 现在按玩家缓存「已写进去的标题 / 每行组件 / 行数」，只有渲染结果真的变了才调用计分板 API；
 * 稳定状态下每秒刷新是 **0 次写入**，也不会再触发那条序列化比较链。
 */
public class ScoreboardManager implements Listener {

    private static final String OBJECTIVE_NAME = "sfp_display";
    /** 行的内部 entry 前缀（不会显示给玩家，显示内容由 customName 决定） */
    private static final String ENTRY_PREFIX = "sfp_line_";

    private final DisplayConfig config;
    /** 每位玩家的计分板 + 「上一次写进去的内容」快照 */
    private final Map<UUID, BoardState> boards = new HashMap<>();
    private final BukkitTask task;

    /** 单个玩家的计分板实例与已写入内容 */
    private static final class BoardState {
        final Scoreboard board;
        final Objective objective;
        /** 每行对应的 {@link Score} 句柄（复用，避免每秒重新创建） */
        final List<Score> scores = new ArrayList<>();
        /** 每行上一次写进去的组件；未写过为 null */
        final List<Component> lines = new ArrayList<>();
        Component title;
        int count;

        BoardState(Scoreboard board, Objective objective) {
            this.board = board;
            this.objective = objective;
        }
    }

    public ScoreboardManager(SfpMain plugin, ConfigManager configManager) {
        this.config = configManager.display();
        int period = Math.max(1, config.getScoreboardRefreshTicks());
        this.task = Bukkit.getScheduler().runTaskTimer(plugin, this::refresh, 20L, period);
    }

    private void refresh() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                apply(player);
            } catch (Throwable ignored) {
                // 单个玩家失败不影响其他玩家
            }
        }
    }

    private void apply(Player player) {
        BoardState state = boards.get(player.getUniqueId());
        // 计分板被别人换掉（或其他插件重置）时重建，避免一直往旧实例写
        if (state == null || player.getScoreboard() != state.board) {
            state = create(player);
            boards.put(player.getUniqueId(), state);
        }

        Component title = DisplayText.render(player, config.getScoreboardTitle());
        if (!Objects.equals(title, state.title)) {
            state.objective.displayName(title);
            state.title = title;
        }

        List<String> lines = config.getScoreboardLines();
        int count = Math.min(lines.size(), DisplayConfig.MAX_LINES);
        if (count != state.count) {
            // 行数变了：重新排分数、补齐句柄、清掉多出来的行
            for (int i = 0; i < count; i++) {
                Score score = scoreAt(state, i);
                score.setScore(count - i);
                Component rendered = DisplayText.render(player, lines.get(i));
                score.customName(rendered);
                state.lines.set(i, rendered);
            }
            for (int i = count; i < state.count; i++) {
                state.board.resetScores(ENTRY_PREFIX + i);
            }
            state.count = count;
            return;
        }
        // 行数没变：逐行比较，只写真正变了的那几行
        for (int i = 0; i < count; i++) {
            Component rendered = DisplayText.render(player, lines.get(i));
            if (!Objects.equals(rendered, state.lines.get(i))) {
                state.scores.get(i).customName(rendered);
                state.lines.set(i, rendered);
            }
        }
    }

    /** 建一个新计分板并把标题/行数状态初始化好（首次出现、或计分板被换掉时） */
    private BoardState create(Player player) {
        Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
        player.setScoreboard(board);
        Component title = DisplayText.render(player, config.getScoreboardTitle());
        Objective objective = board.registerNewObjective(OBJECTIVE_NAME, Criteria.DUMMY, title);
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        try {
            objective.numberFormat(NumberFormat.blank());   // 隐藏行尾的分数数字
        } catch (Throwable ignored) {
            // 旧版本没有该 API，分数数字会显示，不影响功能
        }
        BoardState state = new BoardState(board, objective);
        state.title = title;
        return state;
    }

    /** 取第 index 行的 {@link Score} 句柄，必要时创建并扩展缓存 */
    private Score scoreAt(BoardState state, int index) {
        while (state.scores.size() <= index) {
            int slot = state.scores.size();
            state.scores.add(state.objective.getScore(ENTRY_PREFIX + slot));
            state.lines.add(null);
        }
        return state.scores.get(index);
    }

    /** 玩家退出时丢弃他的计分板实例（下线后不再需要） */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        boards.remove(event.getPlayer().getUniqueId());
    }

    public void shutdown() {
        if (task != null) task.cancel();
    }
}
