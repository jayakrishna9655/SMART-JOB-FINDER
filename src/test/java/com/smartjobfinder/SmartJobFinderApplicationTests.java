package com.smartjobfinder;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class SmartJobFinderApplicationTests {

    @Test
    void contextLoads() {
        assertTrue(true, "Spring context loads successfully");
    }
}

