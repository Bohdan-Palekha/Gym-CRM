package com.gymcrm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

//DataSource, Hibernate, JPA transaction manager and Spring Data repositories are auto-configured from
//spring.datasource.* / spring.jpa.* / spring.flyway.*; the schema is owned by Flyway (src/main/resources/db/migration)
//hibernate demo is in runner.DemoDataRunner via demo profile
@EnableDiscoveryClient
@SpringBootApplication
public class GymApplication {

    public static void main(String[] args) {
        SpringApplication.run(GymApplication.class, args);
    }
}
