package com.geezee.api.wishlist.repository;

import com.geezee.api.persistence.JdbcSupport;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class WishlistRepository {
    private final JdbcSupport jdbc;
    public WishlistRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    public List<String> productIds(String user) {
        return jdbc.rows("select product_id from wishlist_items where user_id=? order by created_at desc,product_id",
                (r, n) -> r.getString("product_id"), user);
    }

    /** Products that no longer exist are skipped. */
    public void add(String user, String product) {
        jdbc.update("insert into wishlist_items(user_id,product_id) select ?,id from products where id=? on conflict do nothing", user, product);
    }

    public void remove(String user, String product) { jdbc.update("delete from wishlist_items where user_id=? and product_id=?", user, product); }
}
