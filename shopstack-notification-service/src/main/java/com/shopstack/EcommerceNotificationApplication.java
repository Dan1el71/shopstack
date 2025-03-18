package com.shopstack;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.retry.annotation.EnableRetry;

@SpringBootApplication
@EnableRetry
public class EcommerceNotificationApplication {

    public static void main(String[] args) {
        SpringApplication.run(EcommerceNotificationApplication.class, args);
    }

}
