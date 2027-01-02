package com.geezee.api.reviews.repository;

import com.geezee.api.persistence.JdbcSupport;
import com.geezee.api.reviews.domain.Review;
import com.geezee.api.reviews.domain.Review.Bought;
import com.geezee.api.reviews.domain.Review.Summary;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class ReviewRepository {
    private static final String SELECT = "select r.*,p.name product_name,p.slug product_slug from product_reviews r join products p on p.id=r.product_id ";
    private final JdbcSupport jdbc;
    private final RowMapper<Review> review;

    public ReviewRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
        this.review = (r, n) -> {
            var photos = new ArrayList<String>();
            jdbc.readJson(r, "photos").forEach(photo -> photos.add(photo.asString("")));
            return new Review(r.getString("id"), r.getString("product_id"), r.getString("product_name"), r.getString("product_slug"),
                    r.getString("order_id"), r.getString("author_name"), r.getInt("rating"), r.getString("body"), photos,
                    r.getString("status"), JdbcSupport.instant(r, "created_at"));
        };
    }

    public List<Bought> bought(String order) {
        return jdbc.rows("""
                select distinct p.id,p.name,p.slug from order_items i join product_variants v on v.id=i.variant_id
                join products p on p.id=v.product_id where i.order_id=? order by p.name
                """, (r, n) -> new Bought(r.getString("id"), r.getString("name"), r.getString("slug")), order);
    }

    public List<Review> forOrder(String order) { return jdbc.rows(SELECT + "where r.order_id=?", review, order); }

    /** A changed review waits to be checked again. */
    public void save(String id, String product, String order, String author, int rating, String body, List<String> photos) {
        jdbc.update("""
                insert into product_reviews(id,product_id,order_id,author_name,rating,body,photos) values (?,?,?,?,?,?,cast(? as jsonb))
                on conflict (order_id,product_id) do update set rating=excluded.rating,body=excluded.body,photos=excluded.photos,
                  status='pending',updated_at=now(),moderated_at=null,moderated_by_user_id=null
                """, id, product, order, author, rating, body, jdbc.writeJson(photos));
    }

    public List<Review> published(String slug, int limit, int offset) {
        return jdbc.rows(SELECT + "where p.slug=? and p.status='published' and r.status='published' order by r.created_at desc,r.id limit ? offset ?",
                review, slug, limit, offset);
    }

    public Summary summary(String slug) {
        return jdbc.one("""
                select count(*) total,coalesce(round(avg(r.rating),1),0) average from product_reviews r join products p on p.id=r.product_id
                where p.slug=? and p.status='published' and r.status='published'
                """, (r, n) -> new Summary(r.getInt("total"), r.getDouble("average")), slug);
    }

    public List<Review> withStatus(String status) {
        return jdbc.rows(SELECT + "where r.status=? order by r.updated_at desc limit 200", review, status);
    }

    public boolean moderate(String id, String status, String actor) {
        return jdbc.update("update product_reviews set status=?,moderated_at=now(),moderated_by_user_id=? where id=?", status, actor, id) > 0;
    }
}
