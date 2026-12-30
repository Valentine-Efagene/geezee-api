-- What shoppers read on the About, FAQ, cancellation and policy pages. These start with the words that were in the web app.
-- {{deliveryTimes}} is where the page lists the delivery times that checkout and emails also use.
CREATE TABLE shop_pages (
	slug text PRIMARY KEY,
	summary text NOT NULL,
	body text NOT NULL,
	updated_on date NOT NULL
);
INSERT INTO shop_pages (slug, summary, body, updated_on) VALUES
('about', 'Geezee Hairs — premium wigs and lace units from Nigeria.', '', '2026-12-30'),
('faq', 'Delivery, pickup, returns and cancellations.', '<h2>How long does delivery take?</h2>
<p>It depends on your state. You see the expected dates at checkout, in your confirmation email and on the tracking page. <a href="/policies/shipping-delivery">Shipping &amp; delivery</a></p>
<h2>Do you deliver outside Nigeria?</h2>
<p>No. You can browse prices in other currencies, but we deliver within Nigeria only and you pay in naira.</p>
<h2>Can I pick up my order?</h2>
<p>Yes, when pickup is offered at checkout. It is free, and the address is shown before you pay. We email you when your order is ready to collect.</p>
<h2>What is the delivery code?</h2>
<p>A four-digit code that shows your parcel reached you. It is in the email we send when your order is out for delivery, and on the tracking page. Give it to the rider only once the parcel is in your hands.</p>
<h2>How do I track my order?</h2>
<p>Use the link in your confirmation email, or enter your order number and phone number. <a href="/track">Track order</a></p>
<h2>Can I return a piece?</h2>
<p>Yes, within 7 days of delivery if it is unused, unaltered and in its original packaging. Contact us before you send anything back. <a href="/policies/returns">Returns &amp; refunds</a></p>
<h2>Can I cancel my order?</h2>
<p>Yes, until we send it out. Before you pay it is cancelled at once. After you pay we check your request, then refund you if we agree. <a href="/cancellations">Cancellations</a></p>
<h2>What if my payment did not go through?</h2>
<p>We hold your pieces for 120 minutes. Open the order from your account or the tracking page and choose Pay now.</p>
<h2>The piece I want is out of stock. What can I do?</h2>
<p>Choose the option you want on its page and leave your email. We will write once when it is back.</p>', '2026-12-30'),
('cancellations', 'Cancel any time before we send your order out.', '<h2>Before you pay</h2>
<p>We hold your pieces for 120 minutes after you last tried to pay. If no payment arrives, the order is cancelled and they go back on sale. You can also pay or cancel sooner from your account, or on the tracking page in the browser you ordered from.</p>
<h2>After you pay</h2>
<p>Open the order from your account, or from the link in your confirmation email, and choose Cancel order. We check each request and email you our answer. If we agree, we refund everything you paid, including delivery, through Paystack. It may take a few business days to reach you.</p>
<h2>Once it has been sent out</h2>
<p>An order that is on its way can no longer be cancelled. You may still be able to return it. <a href="/policies/returns">Returns &amp; refunds</a></p>', '2026-12-30'),
('shipping-delivery', 'How we deliver across Nigeria, typical timelines, and what happens after you pay.', '<h2>Where we deliver</h2>
<p>We deliver to addresses across Nigeria. The delivery fee for your state is shown at checkout before you pay.</p>
<h2>After you pay</h2>
<p>Your order is confirmed when Paystack reports a successful payment. You will receive an email with your order number and a summary of what you bought.</p>
<p>We prepare your order for dispatch. If we need to clarify your address or availability, we will call or email you using the details you provided at checkout.</p>
<h2>Typical delivery times</h2>
<p>These are estimates after payment is confirmed, not including public holidays or events outside our control:</p>
<p>{{deliveryTimes}}</p>
<h2>Pickup in Lagos</h2>
<p>When pickup is available, you can choose it at checkout for free. The pickup address is shown there before you pay, and we will email you when your order is ready to collect.</p>
<h2>If something goes wrong</h2>
<p>If your parcel is delayed, damaged in transit, or does not match what you ordered, contact us as soon as you can with your order number. We will work with you and our courier to resolve it.</p>', '2026-12-25'),
('returns', 'When you can return a unit, how to start a return, and how refunds work.', '<h2>Our approach</h2>
<p>We want you to love your piece. Because wigs and lace units are hygiene-sensitive, returns are limited to unused items in resaleable condition.</p>
<h2>Eligibility</h2>
<p>You may request a return within 7 calendar days of delivery if:</p>
<ul>
<li>The unit is unused, unworn, and unaltered (no cutting, colouring, or installation)</li>
<li>Original packaging, labels, and protective materials are intact</li>
<li>You have proof of purchase (order number or confirmation email)</li>
</ul>
<h2>Items we cannot accept back</h2>
<p>For health and hygiene reasons, we cannot accept returns on opened, worn, installed, or customised units, or on items marked final sale.</p>
<h2>How to start a return</h2>
<p>Message us on WhatsApp or reply to your order confirmation email with your order number and the reason for the return. We will confirm whether the item qualifies and give you instructions for sending it back or arranging a pickup where available.</p>
<p>Do not send items back without our confirmation — unsolicited returns may not be processed.</p>
<h2>Refunds</h2>
<p>Once we receive and inspect an approved return, we will refund the product price for the returned item(s). We may deduct a restocking fee to cover the cost of the transaction. Delivery fees are non-refundable unless the mistake was ours (wrong item sent, defective unit we failed to catch, or similar).</p>
<p>Approved refunds are sent through Paystack and may take a few business days to reach you.</p>
<h2>Exchanges</h2>
<p>If you need a different length, colour, or variant, contact us before returning. Where stock allows, we may offer an exchange instead of a refund.</p>', '2026-12-30'),
('privacy', 'What personal data we collect, why we use it, and how we keep it safe.', '<h2>Who we are</h2>
<p>Geezee Hairs (“we”, “us”) operates this website and processes orders for premium wigs and lace units in Nigeria.</p>
<h2>Data we collect</h2>
<p>When you shop or create an account, we may collect:</p>
<ul>
<li>Name, phone number, email address, and delivery address</li>
<li>Order history, items purchased, and delivery choices</li>
<li>Account login credentials (stored securely; we never store your card number)</li>
<li>Messages you send us (email, WhatsApp, or support channels)</li>
</ul>
<h2>Payment data</h2>
<p>Card and bank payments are handled by Paystack. Paystack collects and processes payment details according to their own privacy policy. We receive payment status, amounts, and references needed to fulfil your order — not your full card number.</p>
<h2>How we use your data</h2>
<p>We use your information to take and deliver orders, send confirmations and updates, prevent fraud, improve our shop, and respond when you contact us. We may send service emails about your orders; we do not sell your personal data to third parties for their marketing.</p>
<h2>Who we share with</h2>
<p>We share only what is needed to run the business:</p>
<ul>
<li>Paystack — payment processing</li>
<li>Courier and logistics partners — delivery to your address</li>
<li>Email and hosting providers — sending order emails and operating the site</li>
</ul>
<h2>Retention and security</h2>
<p>We keep order and account records as long as needed for legal, tax, and customer-support purposes. We use industry-standard hosting and encryption in transit (HTTPS) for the website and API.</p>
<h2>Your choices</h2>
<p>If you have an account, you can download your data or delete your account from the Security page. You can also ask us what data we hold about you, correct inaccurate details, or request deletion. We keep records we are required to keep (for example open orders or tax records). Contact us using the details on this site.</p>', '2025-11-29'),
('terms', 'Rules for using this website, placing orders, and what to expect from us.', '<h2>Agreement</h2>
<p>By using this website, creating an account, or placing an order, you agree to these terms. If you do not agree, please do not use the site.</p>
<h2>Shopping and prices</h2>
<p>Prices are shown in Nigerian Naira (₦) unless we clearly state otherwise. Product photos are representative; minor colour variation between screens and natural light is normal for hair products.</p>
<p>An order is not binding until payment succeeds via Paystack. We may cancel an order if an item is out of stock, if fraud is suspected, or if we cannot verify your contact or address — we will refund any payment taken in those cases.</p>
<h2>Availability and descriptions</h2>
<p>We aim to keep stock and descriptions accurate. If we discover an error after you pay, we will contact you to offer a corrected price, a substitute, or a full refund.</p>
<h2>Delivery and risk</h2>
<p>Delivery terms are set out in our Shipping &amp; delivery policy. Risk of loss passes to you when the courier marks the parcel as delivered to your address or when you collect a pickup order.</p>
<h2>Returns</h2>
<p>Returns and refunds are governed by our Returns &amp; refunds policy, which forms part of these terms.</p>
<h2>Accounts</h2>
<p>You are responsible for keeping your login details safe. Guest checkout is available; you do not need an account to buy.</p>
<h2>Limitation of liability</h2>
<p>We are not liable for indirect or consequential losses. Our total liability for any order is limited to the amount you paid for that order, except where Nigerian law does not allow that limitation.</p>
<h2>Changes and law</h2>
<p>We may update these terms from time to time; the date at the top of this page shows when they last changed. Nigerian law applies. Disputes should first be raised with us so we can try to resolve them informally.</p>', '2025-11-29');

-- The home page tiles. A null picture shows the one that comes with the web app.
CREATE TABLE texture_tiles (
	texture hair_texture PRIMARY KEY,
	image_url text,
	alt text NOT NULL,
	description text NOT NULL
);
INSERT INTO texture_tiles (texture, alt, description) VALUES
('straight', 'Straight', 'Silky red-carpet lengths and sharp bobs.'),
('wavy', 'Wavy', 'Soft glam from lob to mid-chest.'),
('curly', 'Curly', 'Volume and bounce with HD lace.');
