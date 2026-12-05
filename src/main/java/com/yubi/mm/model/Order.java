package com.yubi.mm.model;
public record Order(long id, String agentId, Side side, double price, int quantity, long timestampNs) {}
