package com.yubi.mm.model;
public record Quote(double bidPrice, int bidSize, double askPrice, int askSize, boolean halted) {
    public boolean isValid() {
        if (halted) return bidSize == 0 && askSize == 0;
        return bidPrice > 0 && askPrice > 0 && bidPrice < askPrice && bidSize >= 0 && askSize >= 0;
    }
}
