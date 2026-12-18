package com.technopartner.todo_app;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// H2 en memoria: el test no necesita Postgres ni Redis (Lettuce conecta de forma perezosa).
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:testdb;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "app.jwt.secret=test-secret-test-secret-test-secret-0123456789"
})
class TodoAppApplicationTests {

    @Test
    void contextLoads() {
    }
}
