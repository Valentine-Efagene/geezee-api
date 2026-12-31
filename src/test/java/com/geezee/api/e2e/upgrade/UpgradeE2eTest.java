package com.geezee.api.e2e.upgrade;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@ApiJourney(title = "Upgrading a live shop", purpose = "The database changes of this round run on a shop that already has data, and keep it.")
class UpgradeE2eTest extends ApiE2eTest {
    private static final String LIVE = "24";
    @Value("${spring.datasource.url}") String url;
    @Value("${spring.datasource.password}") String password;
    private JdbcTemplate old;
    private DataSource source;

    /** A second database, stopped at the version that is live. */
    @BeforeAll
    void liveShop() {
        db.execute("drop database if exists geezee_e2e_upgrade");
        db.execute("create database geezee_e2e_upgrade");
        source = new DriverManagerDataSource(url.replaceFirst("/geezee_e2e$", "/geezee_e2e_upgrade"), "geezee", password);
        flyway(LIVE).migrate();
        old = new JdbcTemplate(source);
        old.update("update shop_settings set delivery_code_max_attempts=12 where id='default'");
        old.execute("""
                insert into products(id,slug,name,texture,colour,lace_type) values ('p','amber','Amber','wavy','Brown','13x6');
                insert into product_variants(id,product_id,sku,label,price_kobo) values ('v18','p','a18','18 inches',100),('v20','p','a20','20 inches',200);
                insert into product_media(id,product_id,url,sort_order) values ('m1','p','https://cdn.test/1.jpg',0),('m2','p','https://cdn.test/2.jpg',1);
                insert into orders(id,status,customer_name,customer_phone,customer_email,subtotal_kobo,delivery_fee_kobo,total_kobo,payment_access_token,pickup)
                  values ('o','paid','Ada','+2348031234567','ada@example.test',100,0,100,'t',true);
                insert into order_items(id,order_id,variant_id,product_name,variant_label,unit_price_kobo,quantity) values ('i','o','v18','Amber','18 inches',100,1);
                insert into orders(id,status,customer_name,customer_phone,customer_email,subtotal_kobo,delivery_fee_kobo,total_kobo,payment_access_token,paystack_reference,pickup)
                  values ('unpaid','placed','Ada','+2348031234567','ada@example.test',100,0,100,'t2','GZ-A1',true),
                    ('refunded','paid','Ada','+2348031234567','ada@example.test',100,0,100,'t3','GZ-B2',true);
                update orders set paystack_transaction_id='77' where id='refunded';
                insert into order_refunds(id,order_id,product_refund_kobo,shipping_refund_kobo,net_refund_kobo,method,status)
                  values ('back','refunded',40,0,40,'paystack','processed');
                """);
        flyway("latest").migrate();
    }

    private Flyway flyway(String target) { return Flyway.configure().dataSource(source).locations("classpath:db/migration").target(target).load(); }

    @Test @Order(1) @DisplayName("The old limit of 12 wrong codes becomes 5, for this shop and for new ones")
    void codeLimit() {
        assertEquals(5, old.queryForObject("select delivery_code_max_attempts from shop_settings where id='default'", Integer.class));
        old.update("insert into shop_settings(id) values ('new')");
        assertEquals(5, old.queryForObject("select delivery_code_max_attempts from shop_settings where id='new'", Integer.class));
    }

    @Test @Order(2) @DisplayName("Products keep their colour and photos, now on each option, and old orders read as before")
    void colours() {
        assertEquals(List.of("Brown", "Brown"), old.queryForList("select colour from product_variants order by id", String.class));
        assertEquals(List.of("Brown", "Brown"), old.queryForList("select colour from product_media order by id", String.class));
        assertEquals(List.of("18 inches", "20 inches"), old.queryForList("select option_label from variant_options order by variant_id", String.class));
        assertEquals(List.of("https://cdn.test/1.jpg", "https://cdn.test/1.jpg"), old.queryForList("select image_url from variant_options", String.class));
        assertEquals("18 inches", old.queryForObject("select variant_label from order_items", String.class));
        assertEquals("Brown", old.queryForObject("select colour from products", String.class));
    }

    @Test @Order(3) @DisplayName("Orders already placed count as paid in full, each payment is kept, and refunds point at theirs")
    void payments() {
        assertEquals(3, old.queryForObject("select count(*) from orders where payment_plan_id='full' and plan_kind='full'", Integer.class));
        assertEquals(List.of("paid", "paid", "placed"), old.queryForList("select status::text from orders order by id", String.class));
        assertEquals("77", old.queryForObject("select paystack_transaction_id from order_payments where order_id='refunded'", String.class));
        assertEquals("refunded", old.queryForObject("select payment_id from order_refunds where id='back'", String.class));
        assertEquals(0, old.queryForObject("select count(*) from order_installments", Integer.class));
    }

    @Test @Order(4) @DisplayName("Pieces already sold are not waiting for stock")
    void allocated() {
        assertEquals(0, old.queryForObject("select count(*) from order_items i join orders o on o.id=i.order_id where i.allocated_at is distinct from o.created_at or i.tell_arrived", Integer.class));
    }

    @Test @Order(5) @DisplayName("Prices stay as they were until there is a sale")
    void prices() {
        assertEquals(List.of(100, 200), old.queryForList("select variant_shown_price_kobo(id) from product_variants order by id", Integer.class));
        assertEquals(0, old.queryForObject("select count(*) from order_items where list_price_kobo is not null", Integer.class));
    }
}
