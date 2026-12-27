package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import jakarta.persistence.metamodel.EntityType;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@IntegrationTest
class SchemaValidationTest {

    @Autowired EntityManager em;

    @Test
    void contextBootsWithHibernateValidate() {
        Set<EntityType<?>> types = em.getMetamodel().getEntities();
        System.out.println("ENTITY COUNT = " + types.size());
        assertThat(types).hasSize(85);
        Set<String> names = types.stream().map(EntityType::getName).collect(Collectors.toSet());
        assertThat(names).contains("Member", "CustomerOrder", "OrderTotal", "BookRatingSummary", "AuditLog");
    }
}
