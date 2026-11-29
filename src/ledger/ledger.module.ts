import { Module } from '@nestjs/common';
import { PaymentsModule } from '../payments/payments.module.js';
import { AdminFinanceController } from './admin-finance.controller.js';
import { LedgerBootstrapService } from './ledger-bootstrap.service.js';
import { LedgerReportingService } from './ledger-reporting.service.js';
import { LedgerService } from './ledger.service.js';

@Module({
  imports: [PaymentsModule],
  controllers: [AdminFinanceController],
  providers: [
    LedgerService,
    LedgerReportingService,
    LedgerBootstrapService,
  ],
  exports: [LedgerService, LedgerReportingService],
})
export class LedgerModule {}