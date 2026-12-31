package com.amsidh.mvc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

@SpringBootApplication
public class DocMindBackend {

    static {
        // PostgreSQL 17 (Debian Trixie) rejects legacy tzdata alias "Asia/Calcutta" sent by Windows JVMs.
        if ("Asia/Calcutta".equals(TimeZone.getDefault().getID())) {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
        }
    }

    public static void main(String[] args) {
        SpringApplication.run(DocMindBackend.class, args);
    }

}
