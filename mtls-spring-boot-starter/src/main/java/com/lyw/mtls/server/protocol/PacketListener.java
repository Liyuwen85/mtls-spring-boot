package com.lyw.mtls.server.protocol;

/**
 * 业务层消息监听器接口。
 *
 * <p>实现此接口并注册为 Spring Bean，即可接收客户端发送的应用数据包。
 * 心跳包由 {@link com.lyw.mtls.server.handler.HeartbeatHandler} 处理，不会到达监听器。
 *
 * <p>通过 {@link #async()} 控制执行模式：
 * <ul>
 *   <li>{@code false}（默认）— 在 Netty IO 线程同步执行，适合轻量快速处理</li>
 *   <li>{@code true} — 提交到独立业务线程池异步执行，适合耗时操作</li>
 * </ul>
 *
 * @see PacketContext
 * @see PacketDispatcher
 */
public interface PacketListener {

    /**
     * 处理收到的数据包。
     *
     * @param ctx 包含入站消息和回写能力的上下文
     */
    void onPacket(PacketContext ctx);

    default boolean async() {
        return false;
    }
}
