package com.geezee.api.admin.finance.web;

public record SettlementSyncResponse(int scanned, int posted, int duplicate, int skipped, int feesRecorded) {}
