package com.geezee.api.geo.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.geo.domain.Locality;
import com.geezee.api.geo.domain.Subdivision;
import java.util.List;

@Repository
public class GeoRepository {
    private final JdbcSupport jdbc;

    public GeoRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    public List<Subdivision> states(String code) {
        return jdbc.rows("""
                SELECT id, code, name, latitude, longitude, delivery_fee_kobo FROM geo_subdivisions
                WHERE country_code = ? AND is_active = true
                ORDER BY sort_order ASC, name ASC
                """, GeoRepository::subdivision, code);
    }

    public Subdivision findByCode(String countryCode, String code) {
        return jdbc.one("""
                SELECT id, code, name, latitude, longitude, delivery_fee_kobo FROM geo_subdivisions
                WHERE country_code = ? AND code = ? AND is_active = true
                LIMIT 1
                """, GeoRepository::subdivision, countryCode, code);
    }

    public Subdivision findByName(String countryCode, String name) {
        return jdbc.one("""
                SELECT id, code, name, latitude, longitude, delivery_fee_kobo FROM geo_subdivisions
                WHERE country_code = ? AND is_active = true AND lower(name) = lower(?)
                LIMIT 1
                """, GeoRepository::subdivision, countryCode, name);
    }

    /** Null puts the state back on the shop's default fee. */
    public boolean setDeliveryFee(String countryCode, String code, Integer kobo) {
        return jdbc.update("UPDATE geo_subdivisions SET delivery_fee_kobo = ? WHERE country_code = ? AND code = ? AND is_active = true",
                kobo, countryCode, code) == 1;
    }

    public List<Locality> localities(String id) {
        return jdbc.rows("""
                SELECT name, geoname_id, latitude, longitude FROM geo_localities
                WHERE subdivision_id = ? AND is_active = true
                ORDER BY sort_order ASC, name ASC
                """, (rs, row) -> new Locality(rs.getString("name"), rs.getInt("geoname_id"),
                rs.getDouble("latitude"), rs.getDouble("longitude")), id);
    }

    public String findLocality(String subdivisionId, String name) {
        return jdbc.one("""
                SELECT name FROM geo_localities
                WHERE subdivision_id = ? AND is_active = true AND lower(name) = lower(?)
                LIMIT 1
                """, (rs, row) -> rs.getString("name"), subdivisionId, name);
    }

    private static Subdivision subdivision(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Subdivision(rs.getString("id"), rs.getString("code"), rs.getString("name"),
                rs.getObject("latitude", Double.class), rs.getObject("longitude", Double.class),
                rs.getObject("delivery_fee_kobo", Integer.class));
    }
}
