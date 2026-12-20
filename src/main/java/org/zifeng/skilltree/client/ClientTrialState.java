package org.zifeng.skilltree.client;

/** 客户端试炼状态（用于试炼内禁止打开技能树）。 */
public final class ClientTrialState {
    private static volatile boolean inTrial = false;

    private ClientTrialState() {
    }

    public static boolean isInTrial() {
        return inTrial;
    }

    public static void setInTrial(boolean value) {
        inTrial = value;
    }

    public static void reset() {
        inTrial = false;
    }
}
