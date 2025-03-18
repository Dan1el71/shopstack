package com.shopstack;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class EcommerceServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(EcommerceServerApplication.class, args);
    }

}
