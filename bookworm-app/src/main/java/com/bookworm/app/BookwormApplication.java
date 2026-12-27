package com.bookworm.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Book Worm online bookstore: one deployable that wires all the domain modules. */
@SpringBootApplication(scanBasePackages = "com.bookworm")
public class BookwormApplication {

    public static void main(String[] args) {
        SpringApplication.run(BookwormApplication.class, args);
    }
}
