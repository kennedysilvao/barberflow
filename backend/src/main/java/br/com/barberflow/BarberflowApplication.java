package br.com.barberflow;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class BarberflowApplication {

    public static void main(String[] args) {
        SpringApplication.run(BarberflowApplication.class, args);
    }

    /** Relógio injetável (UTC) para regras dependentes de tempo e testes determinísticos. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
