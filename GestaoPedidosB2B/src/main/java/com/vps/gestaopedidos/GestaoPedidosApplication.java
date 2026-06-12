package com.vps.gestaopedidos;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class GestaoPedidosApplication {

    public static void main(String[] args) {
        SpringApplication.run(GestaoPedidosApplication.class, args);
    }
}
