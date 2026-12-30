package io.github.mikpaszkowski.flashsale.paymentmock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PaymentProviderMockApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentProviderMockApplication.class, args);
    }
}
