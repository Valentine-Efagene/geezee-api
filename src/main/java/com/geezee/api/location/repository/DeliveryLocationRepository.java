package com.geezee.api.location.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.location.domain.DeliveryLocation;
import com.geezee.api.location.domain.DeliveryLocation.Country;
import com.geezee.api.location.domain.DeliveryLocation.State;

@Repository
public class DeliveryLocationRepository {
    private final JdbcSupport jdbc;

    public DeliveryLocationRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }


    public Country findCountry(String country) {
        return jdbc.one("""
                select code,name from geo_countries where is_active and (code=upper(?) or lower(name)=lower(?))
                order by (code=upper(?)) desc limit 1
                """, (r, n) -> new Country(r.getString("code"), r.getString("name")), country, country, country);
    }

    public State findState(String code, String state) {
        return jdbc.one("""
                select name,delivery_fee_kobo from geo_subdivisions
                where country_code=? and is_active and (code=? or lower(name)=lower(?))
                order by (code=?) desc limit 1
                """, (r, n) -> new State(r.getString("name"), r.getObject("delivery_fee_kobo", Integer.class)), code, state, state, state);
    }

    public void insert(DeliveryLocation loc) {
        jdbc.update("""
                insert into locations(id,country_code,country_name,city,state,address,latitude,longitude,
                    recipient_first_name,recipient_last_name,phone,whatsapp_number,landmark)
                values(?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, loc.id(), loc.countryCode(), loc.countryName(), loc.city(), loc.state(), loc.address(), loc.latitude(), loc.longitude(),
                loc.recipientFirstName(), loc.recipientLastName(), loc.phone(), loc.whatsappNumber(), loc.landmark());
    }

    public DeliveryLocation find(String id) {
        return jdbc.one("select * from locations where id=?", (r, n) -> new DeliveryLocation(r.getString("id"),
                r.getString("country_code"), r.getString("country_name"), r.getString("city"), r.getString("state"),
                r.getString("address"), r.getObject("latitude", Double.class), r.getObject("longitude", Double.class),
                r.getString("recipient_first_name"), r.getString("recipient_last_name"), r.getString("phone"),
                r.getString("whatsapp_number"), r.getString("landmark")), id);
    }
}
