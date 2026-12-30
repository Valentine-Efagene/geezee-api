package com.geezee.api.e2e.upgrade;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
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
    private JdbcTemplate old;
    private DataSource source;

    /** A second database, stopped at the version that is live. */
    @BeforeAll
    void liveShop() {
        db.execute("drop database if exists geezee_e2e_upgrade");
        db.execute("create database geezee_e2e_upgrade");
        source = new DriverManagerDataSource(url.replaceFirst("/geezee_e2e$", "/geezee_e2e_upgrade"), "geezee", "geezee");
        flyway(LIVE).migrate();
        old = new JdbcTemplate(source);
        old.update("update shop_settings set delivery_code_max_attempts=12 where id='default'");
        flyway("latest").migrate();
    }

    private Flyway flyway(String target) { return Flyway.configure().dataSource(source).locations("classpath:db/migration").target(target).load(); }

    @Test @Order(1) @DisplayName("The old limit of 12 wrong codes becomes 5, for this shop and for new ones")
    void codeLimit() {
        assertEquals(5, old.queryForObject("select delivery_code_max_attempts from shop_settings where id='default'", Integer.class));
        old.update("insert into shop_settings(id) values ('new')");
        assertEquals(5, old.queryForObject("select delivery_code_max_attempts from shop_settings where id='new'", Integer.class));
    }
}
