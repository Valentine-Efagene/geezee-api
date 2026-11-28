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
import { PgEnum, pgEnumEq } from '../db/pg-enum.js';
import { and, desc, eq } from 'drizzle-orm';
import { orders } from '../db/schema.js';
import {
  createRefundSchema,
  financeQuerySchema,
  type CreateRefundDto,
} from './admin-finance.schemas.js';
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
  ) {}

  @Get('finance/summary')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Finance summary (product vs shipping)' })
  async summary(@Query() query: Record<string, string>) {
    const parsed = financeQuerySchema.parse(query);
    return this.reporting.summary(
      parsed.from ? new Date(parsed.from) : undefined,
      parsed.to ? new Date(parsed.to) : undefined,
    );
  }

  @Get('finance/journal')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Journal entries' })
  async journal(@Query() query: Record<string, string>) {
    const parsed = financeQuerySchema.parse(query);
    return this.reporting.listJournal({
      from: parsed.from ? new Date(parsed.from) : undefined,
      to: parsed.to ? new Date(parsed.to) : undefined,
      limit: parsed.limit,
    });
  }

  @Get('finance/accounts')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Chart of accounts' })
  accounts() {
    return this.reporting.listAccounts();
  }

  @Get('orders')
  @Can(CatalogAdminPolicy, 'manage')
  @ApiOperation({ summary: 'Paid orders (finance picker)' })
  async paidOrders() {
    const rows = await this.db
      .select({
        id: orders.id,
        customerName: orders.customerName,
        customerPhone: orders.customerPhone,
        subtotalKobo: orders.subtotalKobo,
        deliveryFeeKobo: orders.deliveryFeeKobo,
        totalKobo: orders.totalKobo,
        createdAt: orders.createdAt,
      })
      .from(orders)
      .where(pgEnumEq(orders.status, PgEnum.orderStatus, 'paid'))
      .orderBy(desc(orders.createdAt))
      .limit(100);
    return rows;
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