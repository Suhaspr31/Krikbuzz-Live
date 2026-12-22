package com.krikbuzz.live;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import java.time.ZoneOffset;
import java.util.TimeZone;

@SpringBootApplication
public class KrikbuzzApplication {
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC));
        SpringApplication.run(KrikbuzzApplication.class, args);
    }
}
