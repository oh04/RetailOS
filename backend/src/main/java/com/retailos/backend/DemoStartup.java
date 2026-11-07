package com.retailos.backend;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="retailos.demo.enabled",havingValue="true")
public class DemoStartup implements ApplicationRunner {
    private final DemoController demo;
    public DemoStartup(DemoController demo) { this.demo=demo; }
    @Override public void run(ApplicationArguments arguments) {
        var result=demo.seed();
        org.slf4j.LoggerFactory.getLogger(DemoStartup.class).info("DEMO_IMPORT_COMPLETE: {}",result.message());
    }
}
