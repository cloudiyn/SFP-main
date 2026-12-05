package cn.starfallplain.sfpmain.bot;

import io.netty.channel.embedded.EmbeddedChannel;

/**
 * 假人专用的「假连接」channel。
 *
 * <p>类名必须保持 {@code FakeChannel}：有些网络层插件在 {@code PlayerJoinEvent} 里用
 * {@code channel.getClass().getSimpleName()} 判断连接真假，只认 {@code FakeChannel} /
 * {@code SpoofedChannel}。名字不对时它们会尝试往管道里注入数据包处理器，发现管道里没有
 * {@code splitter} 就把 channel 关掉、再抛 {@code IllegalStateException("player channel
 * was not injected")}；这个异常会从 {@code PlayerList#placeNewPlayer} 冒出来，把假人的
 * 加入流程打断（QLInstruments 的 SparrowUI 就是这样，2.17.1 修复）。</p>
 *
 * <p>其余行为与 {@link EmbeddedChannel} 完全一致：它是「已连接」状态，写入只会进自己的
 * outbound 队列、不会真的发网络，队列由 {@code BotManager} 定期清空。</p>
 */
final class FakeChannel extends EmbeddedChannel {
}
