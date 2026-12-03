package com.mockdrive;

/** 服务 -> 界面共享的运行状态（同进程静态变量，界面 1 秒轮询一次就行）。 */
public final class DriveStatus {

    public static volatile boolean running = false;
    public static volatile String mode = "";
    public static volatile double speedKmh = 0;
    public static volatile double lat = 0;
    public static volatile double lon = 0;
    public static volatile double heading = 0;
    public static volatile String info = "";
    /** 跟随模式：是否已经锁定方向 */
    public static volatile boolean headingLocked = false;
    /** 跟随模式：累计探测次数 */
    public static volatile int probes = 0;

    private DriveStatus() {
    }
}
