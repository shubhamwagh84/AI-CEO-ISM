package com.aiceo.ism;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class AiCeoIsmApplication {
    public static void main(String[] args) {
        SpringApplication.run(AiCeoIsmApplication.class, args);
    }
}
