package com.saipramod.day04;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * One annotation does three jobs — that is the whole Day 4 point:
 *  - @SpringBootConfiguration: this class is a configuration source.
 *  - @EnableAutoConfiguration: scan META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
 *    on the classpath and apply every auto-configuration whose @Conditional
 *    conditions match (e.g. DispatcherServletAutoConfiguration matches
 *    because spring-boot-starter-web put Tomcat + Spring MVC on the classpath).
 *  - @ComponentScan: pick up @RestController beans in this package.
 *
 * Alternative: @SpringBootApplication(exclude = X.class) to turn one
 * auto-configuration off — the interview answer for "how do you disable
 * an auto-configuration you don't want".
 */
@SpringBootApplication
public class Day04Application {
    public static void main(String[] args) {
        SpringApplication.run(Day04Application.class, args);
    }
}
