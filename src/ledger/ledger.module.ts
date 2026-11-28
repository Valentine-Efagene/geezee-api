import { Module } from '@nestjs/common';
import { AdminFinanceController } from './admin-finance.controller.js';
import { LedgerBootstrapService } from './ledger-bootstrap.service.js';
import { LedgerReportingService } from './ledger-reporting.service.js';
import { LedgerService } from './ledger.service.js';

@Module({
  controllers: [AdminFinanceController],
  providers: [
    LedgerService,
    LedgerReportingService,
    LedgerBootstrapService,
  ],
  exports: [LedgerService, LedgerReportingService],
})
export class LedgerModule {}