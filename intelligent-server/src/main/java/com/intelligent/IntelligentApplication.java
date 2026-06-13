package com.intelligent;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@MapperScan("com.intelligent.domain.mapper")
public class IntelligentApplication {

    public static void main(String[] args) {
        SpringApplication.run(IntelligentApplication.class, args);
    }
}
