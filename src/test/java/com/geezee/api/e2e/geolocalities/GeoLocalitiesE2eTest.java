package com.geezee.api.e2e.geolocalities;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;

@ApiJourney(title = "Nigeria LGA names", purpose = "Each local government appears once with a clean name, and old spellings on orders still resolve.")
class GeoLocalitiesE2eTest extends ApiE2eTest {
    @Test @Order(1) @DisplayName("Duplicate Lagos LGAs collapse to one clean name and old order cities are remapped")
    void cleansDuplicates() throws Exception {
        db.update("insert into geo_localities(id,subdivision_id,name,geoname_id) values (?,?,?,?)",
                "old-ifako", "ng-la", "Ifako-Ijaiye Local Government Area", 11);
        db.update("insert into geo_localities(id,subdivision_id,name,geoname_id) values (?,?,?,?)",
                "alt-ifako", "ng-la", "Ifako/Ijaye", 12);
        db.update("insert into geo_localities(id,subdivision_id,name,geoname_id) values (?,?,?,?)",
                "old-oshodi", "ng-la", "Oshodi-Isolo Local Government Area", 13);
        db.update("insert into geo_localities(id,subdivision_id,name,geoname_id) values (?,?,?,?)",
                "alt-oshodi", "ng-la", "Oshodi/Isolo", 14);
        db.update("insert into geo_localities(id,subdivision_id,name,geoname_id) values (?,?,?,?)",
                "island", "ng-la", "Lagos Island Local Government Area", 15);
        db.update("insert into locations(id,country_code,country_name,city,state,address) values (?,?,?,?,?,?)",
                "loc-1", "NG", "Nigeria", "Ifako/Ijaye", "Lagos", "1 Old Road");

        String sql = new String(new ClassPathResource("db/migration/V17__clean_ng_localities.sql").getInputStream().readAllBytes(),
                StandardCharsets.UTF_8);
        for (String statement : sql.split(";"))
            if (!statement.isBlank()) db.execute(statement);

        var names = get("/geo/NG/LA/cities").expect(200).body().path("items").findValuesAsString("name");
        assertTrue(names.contains("Ifako-Ijaiye"), names.toString());
        assertTrue(names.contains("Oshodi-Isolo"), names.toString());
        assertTrue(names.contains("Lagos Island"), names.toString());
        assertFalse(names.contains("Ifako/Ijaye"), names.toString());
        assertFalse(names.stream().anyMatch(n -> n.contains("Local Government Area")), names.toString());
        assertEquals(1, names.stream().filter(n -> n.equals("Ifako-Ijaiye")).count());
        assertEquals("Ifako-Ijaiye", db.queryForObject("select city from locations where id='loc-1'", String.class));
        assertEquals(List.of("Ifako-Ijaiye"), db.queryForList(
                "select name from geo_localities where subdivision_id='ng-la' and name ilike '%ifako%'", String.class));
    }
}
