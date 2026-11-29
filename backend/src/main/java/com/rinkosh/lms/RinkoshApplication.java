package com.rinkosh.lms;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class RinkoshApplication {

    public static void main(String[] args) {
        SpringApplication.run(RinkoshApplication.class, args);
    }
}
