export type ChartSeedRow = {
  code: string;
  name: string;
  type: 'asset' | 'revenue' | 'contra_revenue';
  sortOrder: number;
};

export const LEDGER_CHART: ChartSeedRow[] = [
  { code: '1100', name: 'PaystackClearing', type: 'asset', sortOrder: 10 },
  { code: '1200', name: 'BankAndCash', type: 'asset', sortOrder: 20 },
  { code: '4000', name: 'ProductSales', type: 'revenue', sortOrder: 100 },
  { code: '4100', name: 'ShippingIncome', type: 'revenue', sortOrder: 110 },
  { code: '4900', name: 'ProductRefunds', type: 'contra_revenue', sortOrder: 200 },
  { code: '4910', name: 'ShippingRefunds', type: 'contra_revenue', sortOrder: 210 },
  { code: '5100', name: 'PaystackFees', type: 'contra_revenue', sortOrder: 220 },
];

export const LEDGER_ACCOUNT_CODES = {
  paystackClearing: '1100',
  bankAndCash: '1200',
  productSales: '4000',
  shippingIncome: '4100',
  productRefunds: '4900',
  shippingRefunds: '4910',
  paystackFees: '5100',
} as const;

export type LedgerAccountCode =
  (typeof LEDGER_ACCOUNT_CODES)[keyof typeof LEDGER_ACCOUNT_CODES];