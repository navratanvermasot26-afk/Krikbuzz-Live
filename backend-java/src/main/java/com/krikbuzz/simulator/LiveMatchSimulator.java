package com.krikbuzz.simulator;

import com.krikbuzz.service.MatchEngineService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "krikbuzz.simulator.enabled", havingValue = "true", matchIfMissing = true)
public class LiveMatchSimulator {

    private static final Logger log = LoggerFactory.getLogger(LiveMatchSimulator.class);
    private final MatchEngineService matchEngineService;

    public LiveMatchSimulator(
            MatchEngineService matchEngineService,
            @Value("${krikbuzz.simulator.interval-ms:3000}") long intervalMs) {
        this.matchEngineService = matchEngineService;
        log.info("LiveMatchSimulator initialized for match 'demo' (interval={}ms)", intervalMs);
    }

    @Scheduled(
            initialDelayString = "${krikbuzz.simulator.initial-delay-ms:2000}",
            fixedDelayString = "${krikbuzz.simulator.interval-ms:3000}"
    )
    public void tickDemoMatch() {
        try {
            matchEngineService.simulateSingleBall("demo");
        } catch (Exception e) {
            log.warn("Simulator tick failed: {}", e.getMessage());
        }
    }
}
