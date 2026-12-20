package org.zifeng.skilltree.client;

/** 客户端缓存的试炼金币余额（服务端权威；仅用于 HUD/商店显示）。 */
public final class ClientTrialCoinState {
    private static volatile int balance = 0;

    private ClientTrialCoinState() {
    }

    public static int getBalance() {
        return balance;
    }

    public static void setBalance(int value) {
        balance = Math.max(0, value);
    }

    public static void reset() {
        balance = 0;
    }
}
