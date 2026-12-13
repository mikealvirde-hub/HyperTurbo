package com.mikebear.hyperturbo;

interface IShizukuTurboService {
    String executeShell(String command);
    String readCpuFrequencies();
    String readMemoryInfo();
    String readThermalInfo();
    void destroy();
}
