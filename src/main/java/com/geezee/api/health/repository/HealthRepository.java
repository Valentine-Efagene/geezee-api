package com.geezee.api.health.repository;

import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.stereotype.Repository;

@Repository
public class HealthRepository {
    private final DataSource dataSource;
    public HealthRepository(DataSource dataSource) { this.dataSource = dataSource; }

    public void checkDatabase() throws SQLException {
        try (var conn = dataSource.getConnection();
                var st = conn.createStatement();
                var rs = st.executeQuery("SELECT 1")) {
            if (!rs.next()) throw new SQLException("SELECT 1 returned no row");
        }
    }
}
