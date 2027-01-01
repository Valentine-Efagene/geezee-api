package com.geezee.api.claude.tools;

import static com.geezee.api.claude.tools.Tool.*;

import com.geezee.api.admin.dashboard.service.DashboardService;
import com.geezee.api.config.GeezeeProperties;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;

@Component
class ShopTools implements ToolSet {
    private final DashboardService dashboard;
    private final GeezeeProperties config;
    ShopTools(DashboardService dashboard, GeezeeProperties config) { this.dashboard = dashboard; this.config = config; }

    @Override public List<Tool> tools() {
        return List.of(
            new Tool("get_overview", "Get overview", "How the shop is doing right now, as on the dashboard: today's income, orders waiting for payment or delivery, late plans, pre-orders to stock, low stock, "
                + "latest orders, this month's best sellers and cancellation requests. Start here for a daily check.", List.of(), (shop, a) -> dashboard.snapshot()),
            new Tool("get_shop_settings", "Get shop settings", "Delivery fees by state, pickup, returns, size guides and the contact details shown in the shop.", List.of(), ShopTools::settings),
            new Tool("get_shop_pages", "Get shop pages", "The shop's own pages, such as About, FAQ and policies, and the home page tiles. Give page to read one in full.",
                List.of(text("page", "Page slug, from the list")), ShopTools::pages),
            new Tool("get_templates", "Get templates", "The wording of the emails and receipts the shop sends. Give code to read one in full.",
                List.of(text("code", "Template code, from the list")), ShopTools::templates),
            new Tool("get_system_status", "Get system status", "Whether the system behind the shop is healthy: database version and size, latest migrations, Paystack in live or test mode, email, sign-in settings, "
                + "Paystack messages received, orders and refunds that look stuck, and how much data there is.", List.of(), this::system));
    }

    private static Object settings(Shop shop, Args a) {
        var out = new LinkedHashMap<String, Object>();
        var saved = shop.one("""
                select default_delivery_fee_kobo,pickup_address,delivery_code_max_attempts wrong_delivery_codes_allowed,restocking_percent,return_exclusions,length_guide,density_guide,cap_size_guide,
                  contact_email,contact_phone,whatsapp_number,instagram_url,tiktok_url,facebook_url,twitter_url,business_address,updated_at from shop_settings where id='default'
                """);
        if (saved != null) out.putAll(saved);
        out.put("statesWithTheirOwnFee", shop.rows("select name as state,delivery_fee_kobo from geo_subdivisions where delivery_fee_kobo is not null order by name"));
        return out;
    }

    private static Object pages(Shop shop, Args a) {
        if (a.text("page") != null) {
            var page = shop.one("select slug,summary,body,updated_on from shop_pages where slug=?", a.text("page"));
            if (page == null) throw new Args.Refused("There is no page " + a.text("page"));
            page.put("body", Jsoup.parseBodyFragment(String.valueOf(page.get("body"))).body().wholeText().replaceAll("\n{3,}", "\n\n").trim());
            return page;
        }
        return Map.of("pages", shop.rows("select slug,summary,updated_on from shop_pages order by slug"), "homePageTiles", shop.rows("select texture,description,alt,image_url from texture_tiles order by texture"));
    }

    private static Object templates(Shop shop, Args a) {
        var code = a.text("code");
        if (code == null) return Map.of("emails", shop.rows("select code,name,description,kind,subject,updated_at from email_templates order by code"),
                "documents", shop.rows("select code,name,description,updated_at from document_templates order by code"));
        var email = shop.one("select code,name,description,kind,subject,text_body,html_body,updated_at from email_templates where code=?", code);
        var found = email != null ? email : shop.one("select code,name,description,html_template,updated_at from document_templates where code=?", code);
        if (found == null) throw new Args.Refused("There is no template " + code);
        return found;
    }

    private Object system(Shop shop, Args a) {
        var out = new LinkedHashMap<String, Object>();
        var key = String.valueOf(config.paystack().secret());
        out.put("environment", config.stage());
        out.put("shop", config.storeUrl());
        out.put("paystackMode", key.contains("_live_") ? "live" : key.contains("_test_") ? "test" : "not set up");
        out.put("emailSending", config.email().enabled());
        out.put("googleSignIn", config.auth().googleClientId() != null && !config.auth().googleClientId().isBlank());
        out.put("twoStepSignInRequiredForOwner", config.auth().requireAdminSecondFactor());
        out.put("owners", shop.rows("select name,totp_enabled_at is not null two_step_sign_in_on,created_at from users where role='admin' order by created_at"));
        out.put("database", shop.one("select now() as time,current_setting('server_version') as version,pg_size_pretty(pg_database_size(current_database())) as size,pg_postmaster_start_time() running_since,"
                + "(select count(*) from pg_stat_activity where datname=current_database()) connections"));
        out.put("latestMigrations", shop.rows("select version,description,installed_on::text installed_on,success from flyway_schema_history order by installed_rank desc limit 5"));
        out.put("failedMigrations", shop.one("select count(*) n from flyway_schema_history where not success").get("n"));
        out.put("paystackMessages", shop.one("select count(*) filter (where processed_at>now()-interval '24 hours') last_24_hours,count(*) filter (where processed_at>now()-interval '7 days') last_7_days,max(processed_at) latest from payment_webhook_inbox"));
        out.put("lookAt", shop.one("""
                select (select count(*) from orders where status='placed' and created_at<now()-interval '3 hours') unpaid_orders_over_3_hours_old,
                  (select count(*) from order_refunds where status in ('failed','needs_attention')) refunds_that_failed,
                  (select count(*) from order_refunds where status in ('pending','processing') and created_at<now()-interval '3 days') refunds_waiting_over_3_days,
                  (select count(*) from order_payments where paid_at<now()-interval '1 day' and paystack_fee_kobo is null and paystack_transaction_id is not null) payments_without_a_fee_after_a_day,
                  (select count(*) from product_waitlist where notify_status='failed') waitlist_emails_that_failed,
                  (select count(*) from products p where p.status='published' and not exists(select 1 from product_media m where m.product_id=p.id)) published_products_without_photos,
                  (select count(*) from product_variants v join products p on p.id=v.product_id where p.status='published' and v.price_kobo<=0) published_options_without_a_price
                """));
        out.put("counts", shop.one("""
                select (select count(*) from orders) orders,(select count(*) from products) products,(select count(*) from product_variants) options,(select count(*) from users where role<>'admin') accounts,
                  (select count(*) from product_reviews) reviews,(select count(*) from journal_entries) ledger_entries
                """));
        return out;
    }
}
