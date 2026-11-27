package cn.starfallplain.sfpmain.bot;

import cn.starfallplain.sfpmain.SfpMain;
import cn.starfallplain.sfpmain.config.Messages;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 动作序列可视化编辑器（2.16.8）。
 * <p>
 * 交互形式参考流行的 NPC 插件：在箱子界面里一排排摆「步骤」，每一步是一个
 * {@link BotStep 动作} + 持续时长（+ 一个整数参数），由 {@link BotActions} 顺序执行。
 * <ul>
 *   <li>左键步骤：时长 +1 秒；右键：-1 秒；</li>
 *   <li>Shift+左键 / Shift+右键：上移 / 下移；</li>
 *   <li>Q / Ctrl+Q：删除该步；快捷栏数字键可改「切快捷栏」步骤的格号；</li>
 *   <li>底排：添加步骤（二级选单）、清空、运行/停止、循环开关、操作说明、关闭。</li>
 * </ul>
 * 每次改动都立即 {@link BotManager#saveData()} 写进 {@code bots.yml}，重启后保留。
 * 所有调用都在 Bukkit 主线程（命令、库存事件、插件任务）。
 */
public final class BotSequenceManager {

    /** 可摆放步骤的槽位数（0~17：前两行 + 第三行的前 9 格） */
    static final int STEP_SLOTS = 18;
    static final int SIZE = 54;
    static final int MENU_SIZE = 27;

    static final int SLOT_ADD = 45;
    static final int SLOT_CLEAR = 46;
    static final int SLOT_RUN = 47;
    static final int SLOT_LOOP = 49;
    static final int SLOT_HELP = 50;
    static final int SLOT_CLOSE = 53;
    /** 类型选单的返回 / 关闭格 */
    static final int MENU_BACK = 22;
    static final int MENU_CLOSE = 26;

    private final SfpMain plugin;
    private final BotManager manager;
    private BukkitTask refreshTask;
    private boolean stopped;

    BotSequenceManager(SfpMain plugin, BotManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public void shutdown() {
        stopped = true;
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
    }

    private Messages messages() {
        return plugin.getConfigManager().messages();
    }

    // ==================== 打开界面 ====================

    /** 打开某个假人的动作序列编辑器（命令入口） */
    public void open(Player viewer, BotManager.Bot bot) {
        if (stopped || !viewer.isOnline() || !viewer.hasPermission("sfpmenu.bot")) return;
        Player target = manager.online(bot);
        if (target == null || target.isDead() || target == viewer) {
            messages().send(viewer, "bot.sequence-unavailable", "", Map.of("name", bot.name));
            return;
        }
        BotSequenceHolder holder = new BotSequenceHolder(this, bot);
        Inventory inventory = Bukkit.createInventory(holder, SIZE, Messages.deserialize(Messages.apply(
                messages().raw("bot.sequence-title", ""), Map.of("name", bot.name))));
        holder.inventory(inventory);
        render(holder);
        // 与其它界面一致：延迟一 tick 再打开，别在命令/事件回调里直接切界面
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (stopped || !viewer.isOnline() || manager.byUuid(bot.uuid) != bot) return;
            viewer.openInventory(inventory);
            if (viewer.getOpenInventory().getTopInventory().getHolder() != holder) return;
            ensureTask();
        });
    }

    /** 打开「添加步骤」的类型选单 */
    private void openStepMenu(Player viewer, BotManager.Bot bot) {
        if (stopped || !viewer.isOnline()) return;
        BotStepMenuHolder holder = new BotStepMenuHolder(this, bot);
        Inventory inventory = Bukkit.createInventory(holder, MENU_SIZE, Messages.deserialize(
                messages().raw("bot.sequence-type-title", "")));
        holder.inventory(inventory);
        for (int slot = 0; slot < MENU_SIZE; slot++) {
            inventory.setItem(slot, pane(Material.BLACK_STAINED_GLASS_PANE));
        }
        BotStep[] types = BotStep.values();
        for (int i = 0; i < types.length && i < MENU_SIZE - 9; i++) {
            inventory.setItem(i, typeItem(types[i]));
        }
        inventory.setItem(MENU_BACK, button(Material.ARROW, "bot.sequence-back"));
        inventory.setItem(MENU_CLOSE, button(Material.BARRIER, "bot.sequence-close"));
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (stopped || !viewer.isOnline()) return;
            viewer.openInventory(inventory);
        });
    }

    // ==================== 渲染 ====================

    private void render(BotSequenceHolder holder) {
        BotManager.Bot bot = holder.bot();
        Inventory inv = holder.getInventory();
        if (inv == null) return;
        for (int slot = 0; slot < SIZE; slot++) {
            inv.setItem(slot, pane(Material.BLACK_STAINED_GLASS_PANE));
        }
        for (int i = 0; i < STEP_SLOTS; i++) {
            if (i < bot.sequence.size()) {
                inv.setItem(i, stepItem(bot.sequence.get(i), i));
            } else {
                inv.setItem(i, pane(Material.LIGHT_GRAY_STAINED_GLASS_PANE));
            }
        }
        inv.setItem(SLOT_ADD, button(Material.EMERALD, "bot.sequence-add"));
        inv.setItem(SLOT_CLEAR, button(Material.LAVA_BUCKET, "bot.sequence-clear"));
        boolean running = manager.actions().isSequenceRunning(bot.uuid);
        inv.setItem(SLOT_RUN, button(running ? Material.RED_DYE : Material.LIME_DYE,
                running ? "bot.sequence-stop" : "bot.sequence-run"));
        inv.setItem(SLOT_LOOP, glowing(button(Material.REPEATER,
                bot.sequenceLoop ? "bot.sequence-loop-on" : "bot.sequence-loop"), bot.sequenceLoop));
        inv.setItem(SLOT_HELP, button(Material.PAPER, "bot.sequence-help"));
        inv.setItem(SLOT_CLOSE, button(Material.BARRIER, "bot.sequence-close"));
    }

    private ItemStack stepItem(BotSequenceStep step, int index) {
        ItemStack item = new ItemStack(step.type().icon());
        ItemMeta meta = item.getItemMeta();
        Map<String, String> ph = placeholders(step);
        ph.put("index", String.valueOf(index + 1));
        ph.put("type", messages().raw("bot.sequence-step-" + step.type().key(), step.type().key()));
        meta.displayName(text("bot.sequence-step-name", ph));
        meta.lore(lore("bot.sequence-step-lore", ph));
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack typeItem(BotStep type) {
        ItemStack item = new ItemStack(type.icon());
        ItemMeta meta = item.getItemMeta();
        Map<String, String> ph = new LinkedHashMap<>();
        ph.put("description", messages().raw("bot.sequence-step-" + type.key() + "-lore", ""));
        ph.put("seconds", seconds(type.defaultTicks()));
        meta.displayName(text("bot.sequence-step-" + type.key(), ph));
        meta.lore(lore("bot.sequence-type-lore", ph));
        item.setItemMeta(meta);
        return item;
    }

    private Map<String, String> placeholders(BotSequenceStep step) {
        Map<String, String> ph = new LinkedHashMap<>();
        ph.put("seconds", seconds(step.ticks()));
        ph.put("ticks", String.valueOf(step.ticks()));
        ph.put("param", paramText(step));
        return ph;
    }

    private String paramText(BotSequenceStep step) {
        return switch (step.type().param()) {
            case NONE -> messages().raw("bot.sequence-param-none", "—");
            case HOTBAR -> Messages.apply(messages().raw("bot.sequence-param-hotbar", ""),
                    Map.of("slot", String.valueOf(step.param())));
            case DEGREES -> Messages.apply(messages().raw("bot.sequence-param-degrees", ""),
                    Map.of("degrees", String.valueOf(step.param())));
        };
    }

    private static String seconds(int ticks) {
        return String.valueOf(Math.round(ticks / 2.0) / 10.0);
    }

    private ItemStack pane(Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.empty());
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack button(Material material, String key) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(messages().component(key, ""));
        List<String> rawLore = messages().rawList(key + "-lore");
        if (!rawLore.isEmpty()) meta.lore(rawLore.stream().map(Messages::deserialize).toList());
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack glowing(ItemStack item, boolean glow) {
        if (!glow) return item;
        ItemMeta meta = item.getItemMeta();
        try {
            meta.setEnchantmentGlintOverride(true);
            item.setItemMeta(meta);
        } catch (Throwable ignored) {
            // 老版本没有这个方法就保持原样，不影响功能
        }
        return item;
    }

    private Component text(String key, Map<String, String> placeholders) {
        return Messages.deserialize(Messages.apply(messages().raw(key, ""), placeholders));
    }

    private List<Component> lore(String key, Map<String, String> placeholders) {
        List<String> rawLore = messages().rawList(key);
        List<Component> out = new ArrayList<>(rawLore.size());
        for (String line : rawLore) {
            out.add(Messages.deserialize(Messages.apply(line, placeholders)));
        }
        return out;
    }

    // ==================== 事件 ====================

    public void click(InventoryClickEvent event, BotSequenceHolder holder) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player viewer)) return;
        BotManager.Bot bot = holder.bot();
        if (!valid(viewer, holder)) {
            viewer.closeInventory();
            return;
        }
        int raw = event.getRawSlot();
        if (raw >= 0 && raw < STEP_SLOTS) {
            clickStep(viewer, bot, holder, raw, event.getClick(), event.getHotbarButton());
            return;
        }
        switch (raw) {
            case SLOT_ADD -> openStepMenu(viewer, bot);
            case SLOT_CLEAR -> {
                bot.sequence.clear();
                manager.saveData();
                messages().send(viewer, "bot.sequence-cleared", "", Map.of());
                render(holder);
            }
            case SLOT_RUN -> {
                if (manager.actions().isSequenceRunning(bot.uuid)) {
                    manager.actions().stopSequence(bot.uuid);
                    messages().send(viewer, "bot.sequence-stopped", "", Map.of());
                } else if (!manager.actions().startSequence(bot)) {
                    messages().send(viewer, "bot.sequence-run-empty", "", Map.of());
                } else {
                    messages().send(viewer, "bot.sequence-running", "", Map.of());
                }
                render(holder);
            }
            case SLOT_LOOP -> {
                boolean on = manager.actions().toggleSequenceLoop(bot);
                manager.saveData();
                messages().send(viewer, on ? "bot.sequence-loop-on-msg" : "bot.sequence-loop-off-msg",
                        "", Map.of());
                render(holder);
            }
            case SLOT_CLOSE -> viewer.closeInventory();
            default -> {
                // 说明按钮 / 填充格：不处理
            }
        }
    }

    private void clickStep(Player viewer, BotManager.Bot bot, BotSequenceHolder holder,
                           int index, ClickType type, int hotbarButton) {
        if (index >= bot.sequence.size()) return;
        BotSequenceStep step = bot.sequence.get(index);
        switch (type) {
            case LEFT -> bot.sequence.set(index, step.withTicks(step.ticks() + 20));
            case RIGHT -> bot.sequence.set(index, step.withTicks(step.ticks() - 20));
            case SHIFT_LEFT -> {
                if (index > 0) java.util.Collections.swap(bot.sequence, index, index - 1);
            }
            case SHIFT_RIGHT -> {
                if (index + 1 < bot.sequence.size()) java.util.Collections.swap(bot.sequence, index, index + 1);
            }
            case DROP, CONTROL_DROP -> {
                bot.sequence.remove(index);
                messages().send(viewer, "bot.sequence-removed", "",
                        Map.of("index", String.valueOf(index + 1)));
            }
            case NUMBER_KEY -> {
                if (step.type().param() == BotStep.StepParam.HOTBAR) {
                    bot.sequence.set(index, step.withParam(hotbarButton + 1));
                }
            }
            default -> {
                return;
            }
        }
        manager.saveData();
        render(holder);
    }

    public void clickStepMenu(InventoryClickEvent event, BotStepMenuHolder holder) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player viewer)) return;
        BotManager.Bot bot = holder.bot();
        if (stopped || !viewer.isOnline() || manager.byUuid(bot.uuid) != bot) {
            viewer.closeInventory();
            return;
        }
        int raw = event.getRawSlot();
        if (raw == MENU_BACK) {
            open(viewer, bot);
            return;
        }
        if (raw == MENU_CLOSE) {
            viewer.closeInventory();
            return;
        }
        BotStep[] types = BotStep.values();
        if (raw < 0 || raw >= types.length || raw >= MENU_SIZE - 9) return;
        if (bot.sequence.size() >= STEP_SLOTS) {
            messages().send(viewer, "bot.sequence-full", "", Map.of());
            return;
        }
        BotStep type = types[raw];
        BotSequenceStep step = BotSequenceStep.of(type);
        bot.sequence.add(step);
        manager.saveData();
        messages().send(viewer, "bot.sequence-added", "", Map.of(
                "type", Messages.apply(messages().raw("bot.sequence-step-" + type.key(), type.key()), Map.of()),
                "seconds", seconds(step.ticks())));
        open(viewer, bot);
    }

    public void drag(InventoryDragEvent event) {
        event.setCancelled(true);
    }

    public void closed() {
        // 界面上没有未提交的状态：每次改动都已立即写回 bots.yml
    }

    private boolean valid(Player viewer, BotSequenceHolder holder) {
        return !stopped && manager.getConfig().isEnabled() && viewer.isOnline()
                && viewer.hasPermission("sfpmenu.bot")
                && manager.byUuid(holder.bot().uuid) == holder.bot()
                && viewer.getOpenInventory().getTopInventory().getHolder() == holder;
    }

    /** 低频刷新：序列跑完 / 被命令停掉时，界面上的「运行/停止」按钮能跟着变 */
    private void ensureTask() {
        if (refreshTask != null || stopped) return;
        refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    private void tick() {
        if (stopped) return;
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            Inventory top = viewer.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof BotSequenceHolder holder && valid(viewer, holder)) {
                render(holder);
            }
        }
    }

    /** 供 BotCommand 处理 /sfp player sequence [名字] 时判断能否打开 */
    public boolean canOpen(Player viewer) {
        return !stopped && viewer.isOnline() && viewer.hasPermission("sfpmenu.bot");
    }

    /** 打开时用到的假人 UUID（供调试/占位） */
    public UUID botId(BotManager.Bot bot) {
        return bot == null ? null : bot.uuid;
    }
}
