import {
  Body,
  Controller,
  Get,
  HttpCode,
  Inject,
  Param,
  Post,
  Query,
} from '@nestjs/common';
import { CurrentUser } from '@nestjs/authentication';
import { Can } from '@nestjs/authorization';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import type { SessionUser } from '../auth/session-user.js';
import { CatalogAdminPolicy } from '../authorization/catalog-admin.policy.js';
import { DRIZZLE, type DrizzleDb } from '../db/db.module.js';
import {
  createRefundSchema,
  financeQuerySchema,
  resolveFinanceRange,
  type CreateRefundDto,
} from './admin-finance.schemas.js';
import { AdminOrdersService } from './admin-orders.service.js';
import { PaystackClient } from '../payments/paystack.client.js';
import { settlementAmountsKobo } from '../payments/paystack-signature.js';
import { LedgerReportingService } from './ledger-reporting.service.js';
import { LedgerService } from './ledger.service.js';
import type { ProductDeductionInput } from './refund-math.js';

@ApiTags('admin')
@ApiBearerAuth('access-token')
@Controller('admin')
export class AdminFinanceController {
  constructor(
    @Inject(DRIZZLE) private readonly db: DrizzleDb,
    private readonly ledger: LedgerService,
    private readonly reporting: LedgerReportingService,
    private readonly paystack: PaystackClient,
    private readonly adminOrders: AdminOrdersService,
  ) {}

  @Get('finance/summary')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Finance summary (product vs shipping)' })
  async summary(@Query() query: Record<string, string>) {
    const parsed = financeQuerySchema.parse(query);
    const range = resolveFinanceRange(parsed);
    return this.reporting.summary(range.from, range.to);
  }

  @Get('finance/journal')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Journal entries' })
  async journal(@Query() query: Record<string, string>) {
    const parsed = financeQuerySchema.parse(query);
    const range = resolveFinanceRange(parsed);
    return this.reporting.listJournal({
      ...range,
      kind: parsed.kind,
      accountCode: parsed.accountCode,
    });
  }

  @Get('finance/refunds')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Recorded refunds' })
  async listRefunds(@Query() query: Record<string, string>) {
    const parsed = financeQuerySchema.parse(query);
    const range = resolveFinanceRange(parsed);
    return this.reporting.listRefunds(range.from, range.to);
  }

  @Get('finance/settlements')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Synced Paystack settlement journal entries' })
  listSettlements() {
    return this.reporting.listSettlements();
  }

  @Get('finance/accounts')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Chart of accounts' })
  accounts() {
    return this.reporting.listAccounts();
  }

  @Post('finance/sync-settlements')
  @HttpCode(200)
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Book Paystack settlements from the Settlements API' })
  async syncSettlements() {
    await this.ledger.warmAccountCache();
    const rows = await this.paystack.listSuccessfulSettlements();
    let posted = 0;
    let duplicate = 0;
    let skipped = 0;
    for (const row of rows) {
      const amounts = settlementAmountsKobo(row);
      const settlementId = row.id != null ? String(row.id) : '';
      if (!settlementId || !amounts) {
        skipped += 1;
        continue;
      }
      try {
        const outcome = await this.db.transaction((tx) =>
          this.ledger.postPaystackSettlement(tx, {
            settlementId,
            ...amounts,
          }),
        );
        if (outcome === 'posted') posted += 1;
        else duplicate += 1;
      } catch {
        skipped += 1;
      }
    }
    return { scanned: rows.length, posted, duplicate, skipped };
  }

  @Get('orders')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Paid orders (finance picker)' })
  paidOrders() {
    return this.adminOrders.listPaidOrders();
  }

  @Get('orders/:orderId')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Order detail (admin)' })
  orderDetail(@Param('orderId') orderId: string) {
    return this.adminOrders.getOrderDetail(orderId);
  }

  @Get('orders/:orderId/refund-context')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Refund caps for an order' })
  refundContext(@Param('orderId') orderId: string) {
    return this.ledger.getRefundContext(orderId);
  }

  @Post('finance/refunds')
  @HttpCode(201)
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Record off-Paystack refund' })
  async createRefund(
    @Body() body: CreateRefundDto,
    @CurrentUser() user: SessionUser,
  ) {
    createRefundSchema.parse(body);
    const ctx = await this.ledger.getRefundContext(body.orderId);

    let deduction: ProductDeductionInput = { kind: 'none' };
    if (body.productDeductionPercent !== undefined) {
      deduction = { kind: 'percent', percent: body.productDeductionPercent };
    } else if (body.productDeductionKobo !== undefined) {
      deduction = { kind: 'fixed', fixedKobo: body.productDeductionKobo };
    }

    const productAmounts = this.ledger.resolveProductRefundAmounts(
      ctx.productRemainingKobo,
      body.productRefundKobo,
      body.productRefundKobo === undefined
        ? deduction
        : { kind: 'none' },
    );

    const shippingRefundKobo = body.shippingRefundKobo ?? 0;

    return this.db.transaction(async (tx) =>
      this.ledger.postOrderRefund(tx, {
        orderId: body.orderId,
        productRefundKobo: productAmounts.productRefundKobo,
        shippingRefundKobo,
        withheldProductKobo: productAmounts.withheldProductKobo,
        deductionKind: productAmounts.deductionKind,
        deductionValue: productAmounts.deductionValue,
        recordedByUserId: user.id,
        note: body.note,
      }),
    );
  }
}