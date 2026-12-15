package com.mikebear.hyperturbo;

interface IShizukuTurboService {
    String executeShell(String command);
    String readCpuFrequencies();
    String readMemoryInfo();
    String readThermalInfo();
    String readPingLatency();
    boolean isPackageRunning(String packageName);
    void stopScreenRecord();
    void destroy();
}
