package com.geezee.api.addresses.repository;

import com.geezee.api.addresses.domain.CustomerAddress;
import com.geezee.api.persistence.JdbcSupport;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class CustomerAddressRepository {
    private final JdbcSupport jdbc;
    public CustomerAddressRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    public List<CustomerAddress> list(String userId) {
        return jdbc.rows("""
                select * from customer_addresses where user_id=?
                order by is_default desc, updated_at desc, created_at desc
                """, CustomerAddressRepository::row, userId);
    }

    public CustomerAddress find(String userId, String id) {
        return jdbc.one("select * from customer_addresses where user_id=? and id=?", CustomerAddressRepository::row, userId, id);
    }

    public int count(String userId) {
        Long n = jdbc.scalar("select count(*) from customer_addresses where user_id=?", Long.class, userId);
        return n == null ? 0 : n.intValue();
    }

    public CustomerAddress insert(CustomerAddress address) {
        return jdbc.one("""
                insert into customer_addresses(id,user_id,recipient_first_name,recipient_last_name,phone,whatsapp_number,
                    state,city,address,landmark,is_default)
                values (?,?,?,?,?,?,?,?,?,?,?) returning *
                """, CustomerAddressRepository::row, address.id(), address.userId(), address.recipientFirstName(),
                address.recipientLastName(), address.phone(), address.whatsappNumber(), address.state(), address.city(),
                address.address(), address.landmark(), address.isDefault());
    }

    public CustomerAddress update(CustomerAddress address) {
        return jdbc.one("""
                update customer_addresses set recipient_first_name=?, recipient_last_name=?, phone=?, whatsapp_number=?,
                    state=?, city=?, address=?, landmark=?, is_default=?, updated_at=now()
                where id=? and user_id=? returning *
                """, CustomerAddressRepository::row, address.recipientFirstName(), address.recipientLastName(),
                address.phone(), address.whatsappNumber(), address.state(), address.city(), address.address(),
                address.landmark(), address.isDefault(), address.id(), address.userId());
    }

    public void clearDefault(String userId) {
        jdbc.update("update customer_addresses set is_default=false, updated_at=now() where user_id=? and is_default", userId);
    }

    public boolean delete(String userId, String id) {
        return jdbc.update("delete from customer_addresses where user_id=? and id=?", userId, id) == 1;
    }

    public CustomerAddress newest(String userId) {
        return jdbc.one("""
                select * from customer_addresses where user_id=? order by created_at desc, id desc limit 1
                """, CustomerAddressRepository::row, userId);
    }

    private static CustomerAddress row(java.sql.ResultSet r, int n) throws java.sql.SQLException {
        return new CustomerAddress(r.getString("id"), r.getString("user_id"), r.getString("recipient_first_name"),
                r.getString("recipient_last_name"), r.getString("phone"), r.getString("whatsapp_number"),
                r.getString("state"), r.getString("city"), r.getString("address"), r.getString("landmark"),
                r.getBoolean("is_default"), JdbcSupport.instant(r, "created_at"), JdbcSupport.instant(r, "updated_at"));
    }
}
