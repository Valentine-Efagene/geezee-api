// Stand-ins for Paystack, Amazon SES, S3, Google sign-in and the leaked-password check, as far as the API and the
// browser can tell. Everything is kept in memory. GET /reset forgets all but the photos, which the home page tiles may
// still show. No packages, so the image is only Node.
import { createHash, createHmac, createSign, generateKeyPairSync, randomInt } from "node:crypto";
import { createServer } from "node:http";

/** Where the browser reaches this server, and where this server reaches the API. */
const { PUBLIC_URL, API_URL, GOOGLE_CLIENT_ID, PAYSTACK_WEBHOOK_SECRET, PORT = "3000" } = process.env;
for (const name of ["PUBLIC_URL", "API_URL", "GOOGLE_CLIENT_ID", "PAYSTACK_WEBHOOK_SECRET"]) {
  if (!process.env[name]) throw new Error(`${name} is not set`);
}
/** The only password the leak check knows. Also in web/e2e/uat/support/stack.ts. */
const LEAKED_PASSWORD = "leaked-password-1";

function paystackSignatureHeader(body) {
  const timestamp = Math.floor(Date.now() / 1000);
  const digest = createHmac("sha512", PAYSTACK_WEBHOOK_SECRET).update(`${timestamp}.${body}`).digest("hex");
  return `t=${timestamp},v1=whk_uat:${digest}`;
}

const naira = (kobo) => `₦${(kobo / 100).toLocaleString("en-NG")}`;
const page = (title, body) =>
  `<!doctype html><html lang="en"><meta name="viewport" content="width=device-width"><title>${title}</title>` +
  `<body style="font:16px system-ui;max-width:32rem;margin:3rem auto;padding:0 1rem">${body}</body></html>`;

const google = generateKeyPairSync("rsa", { modulusLength: 2048 });

/** What Google's button hands the browser once someone picks their account. */
function googleToken(email) {
  const part = (value) => Buffer.from(JSON.stringify(value)).toString("base64url");
  const body = `${part({ alg: "RS256", kid: "uat" })}.${part({
    iss: "https://accounts.google.com", aud: GOOGLE_CLIENT_ID, sub: `google-${email}`, email, email_verified: true, name: "Tola Ade",
    exp: Math.floor(Date.now() / 1000) + 600,
  })}`;
  return `${body}.${createSign("RSA-SHA256").update(body).sign(google.privateKey, "base64url")}`;
}

const payments = new Map();
const mails = [];
const refunds = [];
const payouts = [];
/** Payments and refunds that an earlier payout already covered. */
const paidOut = new Set();
const files = new Map();

const feeOf = (payment) => Math.round(payment.amount * 0.015);

const webhook = (event, status, payment) =>
  tellShop(event, {
    id: payment.id,
    status,
    reference: payment.reference,
    amount: payment.amount,
    fees: status === "success" ? feeOf(payment) : null,
    metadata: payment.metadata,
  });

async function tellShop(event, data) {
  const body = JSON.stringify({ event, data });
  const response = await fetch(`${API_URL}/webhooks/paystack`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "Paystack-Signature": paystackSignatureHeader(body),
    },
    body,
  });
  if (!response.ok) throw new Error(`Webhook answered ${response.status}`);
}

function payPage(payment, notice = "") {
  return page(
    "Paystack Checkout",
    `<h1>Pay ${naira(payment.amount)}</h1><p>${payment.email}</p>${notice ? `<p role="alert">${notice}</p>` : ""}` +
      `<form method="post"><button name="card" value="good">Pay with a good card</button> ` +
      `<button name="card" value="bad">Pay with a declined card</button> ` +
      `<button name="card" value="late">Pay, but tell the shop late</button></form>`,
  );
}

const server = createServer(async (req, res) => {
  const { pathname } = new URL(req.url ?? "/", PUBLIC_URL);
  const chunks = [];
  for await (const chunk of req) chunks.push(chunk);
  const raw = Buffer.concat(chunks);
  const json = (status, body) =>
    res.writeHead(status, { "Content-Type": "application/json" }).end(JSON.stringify(body));
  const html = (status, body) => res.writeHead(status, { "Content-Type": "text/html; charset=utf-8" }).end(body);

  try {
    if (pathname === "/transaction/initialize") {
      const body = JSON.parse(raw.toString());
      if (payments.has(body.reference)) {
        return json(400, { status: false, message: "Duplicate Transaction Reference", code: "duplicate_reference" });
      }
      payments.set(body.reference, { ...body, id: randomInt(1e9), status: "abandoned" });
      return json(200, {
        status: true,
        data: { authorization_url: `${PUBLIC_URL}/pay/${body.reference}`, reference: body.reference },
      });
    }
    if (pathname.startsWith("/transaction/verify/")) {
      const payment = payments.get(pathname.split("/").pop() ?? "");
      if (!payment) return json(404, { status: false, message: "Transaction reference not found." });
      return json(200, { status: true, data: { id: payment.id, status: payment.status, amount: payment.amount, fees: feeOf(payment) } });
    }
    if (pathname === "/settlement") return json(200, { status: true, data: payouts, meta: { pageCount: 1 } });
    if (pathname === "/payout") {
      // Paystack pays out everything paid since the last payout, less its fee and any refunds.
      const sales = [...payments.values()].filter((p) => p.status === "success" && !paidOut.has(p));
      const returned = refunds.filter((r) => r.status !== "failed" && !paidOut.has(r));
      for (const item of [...sales, ...returned]) paidOut.add(item);
      const total = sales.reduce((sum, p) => sum + p.amount, 0);
      const deducted = returned.reduce((sum, r) => sum + r.amount, 0);
      const fees = sales.reduce((sum, p) => sum + feeOf(p), 0);
      payouts.unshift({
        id: randomInt(1e9), status: "success", total_processed: total, total_fees: fees, total_amount: total - fees,
        effective_amount: total - fees - deducted, deductions: deducted || null,
      });
      return json(200, { total, fees, deducted });
    }
    if (pathname === "/refund" && req.method === "POST") {
      const body = JSON.parse(raw.toString());
      const payment = [...payments.values()].find((p) => String(p.id) === body.transaction || p.reference === body.transaction);
      if (!payment) return json(404, { status: false, message: "Transaction not found" });
      if (refunds.some((r) => r.reference === body.reference)) {
        return json(409, { status: false, message: `A refund with reference ${body.reference} already exists` });
      }
      const refund = { id: randomInt(1e9), reference: body.reference, transaction: payment.id, amount: body.amount, currency: "NGN", status: "pending" };
      refunds.push(refund);
      return json(200, { status: true, message: "Refund has been queued for processing", data: refund });
    }
    if (pathname === "/refund") {
      const reference = new URL(req.url ?? "/", PUBLIC_URL).searchParams.get("reference");
      return json(200, { status: true, data: refunds.filter((r) => !reference || r.reference === reference), meta: { pageCount: 1 } });
    }
    if (pathname === "/refunds/finish") {
      // As Paystack documents it: the event names the payment, not the refund.
      const waiting = refunds.filter((r) => r.status === "pending");
      for (const refund of waiting) {
        refund.status = "processed";
        const payment = [...payments.values()].find((p) => p.id === refund.transaction);
        await tellShop("refund.processed", {
          status: "processed", transaction_reference: payment?.reference, refund_reference: String(randomInt(1e9)),
          amount: String(refund.amount), currency: "NGN",
        });
      }
      return json(200, { finished: waiting.length });
    }
    if (pathname === "/reset") {
      refunds.length = 0;
      payments.clear();
      payouts.length = 0;
      paidOut.clear();
      mails.length = 0;
      return json(200, { ok: true });
    }

    if (pathname.startsWith("/pay/")) {
      const payment = payments.get(pathname.split("/").pop() ?? "");
      if (!payment) return html(404, page("Paystack", "Unknown payment"));
      if (req.method === "GET") return html(200, payPage(payment));
      const card = new URLSearchParams(raw.toString()).get("card");
      if (card === "bad") {
        payment.status = "failed";
        await webhook("charge.failed", "failed", payment);
        return html(200, payPage(payment, "Your card was declined. Try another card."));
      }
      payment.status = "success";
      // "late" never sends it, so the order can only be confirmed by asking Paystack.
      if (card !== "late") await webhook("charge.success", "success", payment);
      return res
        .writeHead(303, {
          Location: `${payment.callback_url}?trxref=${payment.reference}&reference=${payment.reference}`,
        })
        .end();
    }

    if (pathname === "/v2/email/outbound-emails") {
      const body = JSON.parse(raw.toString());
      mails.unshift({
        to: body.Destination.ToAddresses.join(",").toLowerCase(),
        subject: body.Content.Simple.Subject.Data,
        html: body.Content.Simple.Body.Html.Data,
      });
      return json(200, { MessageId: `uat-${mails.length}` });
    }
    if (pathname.startsWith("/inbox/")) {
      const to = decodeURIComponent(pathname.slice("/inbox/".length)).toLowerCase();
      const mail = mails.find((m) => m.to === to);
      return html(
        200,
        page("Inbox", mail ? `<h1>${mail.subject}</h1><article>${mail.html}</article>` : "<p>No email yet</p>"),
      );
    }

    // Photo storage: the dashboard PUTs to a presigned S3 URL from the browser.
    if (pathname.startsWith("/geezee-uat/")) {
      const key = pathname.slice("/geezee-uat/".length);
      const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "*", "Access-Control-Allow-Methods": "*" };
      if (req.method === "PUT") files.set(key, { type: req.headers["content-type"], body: raw });
      const file = files.get(key);
      if (req.method !== "GET") return res.writeHead(200, cors).end();
      return file ? res.writeHead(200, { ...cors, "Content-Type": file.type ?? "image/png" }).end(file.body) : res.writeHead(404, cors).end();
    }
    if (pathname.startsWith("/range/")) {
      const hash = createHash("sha1").update(LEAKED_PASSWORD).digest("hex").toUpperCase();
      return html(200, hash.startsWith(pathname.slice("/range/".length)) ? `${hash.slice(5)}:3` : "");
    }
    if (pathname === "/google-keys") {
      return json(200, { keys: [{ ...google.publicKey.export({ format: "jwk" }), kid: "uat", alg: "RS256", use: "sig" }] });
    }
    if (pathname.startsWith("/google-token/")) return html(200, googleToken(decodeURIComponent(pathname.split("/").pop())));
    if (pathname === "/health") return json(200, { ok: true });
    return json(404, { message: "Not found" });
  } catch (error) {
    console.error("Stand-ins:", error);
    json(500, { message: String(error) });
  }
});
server.listen(Number(PORT), () => console.log(`Stand-ins for ${API_URL} are at ${PUBLIC_URL}`));
for (const signal of ["SIGINT", "SIGTERM"]) process.once(signal, () => process.exit(0));
