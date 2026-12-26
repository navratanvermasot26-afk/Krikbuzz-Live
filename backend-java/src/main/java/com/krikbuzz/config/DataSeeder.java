package com.krikbuzz.config;

import com.krikbuzz.entity.CricketMatch;
import com.krikbuzz.entity.User;
import com.krikbuzz.repository.CricketMatchRepository;
import com.krikbuzz.repository.PlayerStatRepository;
import com.krikbuzz.repository.UserRepository;
import com.krikbuzz.scoring.CricketScoringService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;

@Component
public class DataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final UserRepository userRepository;
    private final CricketMatchRepository matchRepository;
    private final PlayerStatRepository playerStatRepository;
    private final CricketScoringService scoringService;
    private final PasswordEncoder passwordEncoder;

    @Value("${krikbuzz.admin.email:admin@krikbuzz.live}")
    private String adminEmail;

    @Value("${krikbuzz.admin.password:admin123}")
    private String adminPassword;

    @Value("${krikbuzz.admin.name:Match Director}")
    private String adminName;

    public DataSeeder(
            UserRepository userRepository,
            CricketMatchRepository matchRepository,
            PlayerStatRepository playerStatRepository,
            CricketScoringService scoringService,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.matchRepository = matchRepository;
        this.playerStatRepository = playerStatRepository;
        this.scoringService = scoringService;
        this.passwordEncoder = passwordEncoder;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedDefaults() {
        String email = adminEmail.trim().toLowerCase(Locale.ROOT);
        if (!userRepository.existsByEmailIgnoreCase(email)) {
            User admin = new User();
            admin.setEmail(email);
            admin.setName(adminName);
            admin.setPasswordHash(passwordEncoder.encode(adminPassword));
            admin.setRole("admin");
            admin.setCreatedAt(Instant.now());
            userRepository.save(admin);
            log.info("Seeded admin account: {}", email);
        }

        if (!matchRepository.existsById("demo")) {
            CricketMatch demo = new CricketMatch();
            demo.setId("demo");
            demo.setTitle("India vs Australia · T20 Live Showcase");
            demo.setTeamA("India");
            demo.setTeamACode("IND");
            demo.setTeamB("Australia");
            demo.setTeamBCode("AUS");
            demo.setCurrentInnings(1);
            demo.setBattingTeamCode("IND");
            demo.setBowlingTeamCode("AUS");
            demo.setStatus("LIVE");
            demo.setMatchCycle(1);
            demo.setLastSeq(0L);
            demo.setStrikerName(CricketScoringService.INDIA_XI.get(0).name());
            demo.setNonStrikerName(CricketScoringService.INDIA_XI.get(1).name());
            demo.setCurrentBowlerName(CricketScoringService.AUSTRALIA_XI.get(8).name());
            demo.setUpdatedAt(Instant.now());
            matchRepository.save(demo);

            playerStatRepository.saveAll(scoringService.createInitialStatsForInnings("demo", 1, 1));
            log.info("Seeded always-live demo match: India vs Australia (id=demo)");
        }
    }
}
