package com.bookworm.app;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Reference data that no API creates: the default store with its policy, the pincode and a member's address. The
 * database outlives a test run, so every method finds before it creates. Flyway seeds the default store; the store
 * here is only created for a database that was not built by the migrations.
 */
@Component
class Fixtures {

    static final String STORE_CODE = "A00-TEST";

    @Autowired JdbcTemplate jdbc;

    UUID store() {
        jdbc.update("insert into store.store(code, name, default_currency_id) "
                + "select ?, 'Test store', c.id from ref.currency c where c.code = 'INR' "
                + "and not exists (select 1 from store.store where status = 'ACTIVE' and not is_deleted)", STORE_CODE);
        UUID id = jdbc.queryForObject("select id from store.store where status = 'ACTIVE' and not is_deleted "
                + "order by code limit 1", UUID.class);
        jdbc.update("insert into store.store_policy(store_id, effective_from, return_window_days) "
                + "select ?, date '2020-01-01', 30 where not exists (select 1 from store.store_policy where store_id = ?)", id, id);
        return id;
    }

    UUID postalArea(String pincode) {
        jdbc.update("insert into ref.state(country_id, code, name) select c.id, 'KA', 'Karnataka' from ref.country c "
                + "where c.iso2 = 'IN' and not exists (select 1 from ref.state s where s.country_id = c.id and s.code = 'KA')");
        UUID state = jdbc.queryForObject("select s.id from ref.state s join ref.country c on c.id = s.country_id "
                + "where c.iso2 = 'IN' and s.code = 'KA'", UUID.class);
        jdbc.update("insert into ref.postal_area(state_id, pincode, city) select ?, ?, 'Bengaluru' "
                + "where not exists (select 1 from ref.postal_area where pincode = ?)", state, pincode, pincode);
        return jdbc.queryForObject("select id from ref.postal_area where pincode = ?", UUID.class, pincode);
    }

    UUID address(UUID memberId, UUID postalAreaId) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into identity.address(id, member_id, recipient_name, phone, line1, postal_area_id) "
                + "values (?, ?, 'Test Reader', '+919876543210', '1 Test Street', ?)", id, memberId, postalAreaId);
        return id;
    }
}
