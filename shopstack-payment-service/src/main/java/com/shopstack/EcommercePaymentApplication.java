package com.shopstack;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class EcommercePaymentApplication {

    public static void main(String[] args) {
        SpringApplication.run(EcommercePaymentApplication.class, args);
    }

}
