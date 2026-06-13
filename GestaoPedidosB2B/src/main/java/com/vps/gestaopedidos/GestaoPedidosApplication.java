package com.vps.gestaopedidos;

import com.vps.gestaopedidos.config.PostgresDatabaseInitializer;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class GestaoPedidosApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(GestaoPedidosApplication.class);
        application.addListeners((ApplicationListener<ApplicationEnvironmentPreparedEvent>) event ->
                PostgresDatabaseInitializer.initialize(event.getEnvironment()));
        application.run(args);
    }
}
