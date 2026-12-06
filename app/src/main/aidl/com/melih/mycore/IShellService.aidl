package com.melih.mycore;

interface IShellService {
    void destroy() = 16777114;
    String getFilteredBatteryDump() = 1;
    String getFullBatteryDump() = 2;
    String getForegroundPackage() = 3;
}
