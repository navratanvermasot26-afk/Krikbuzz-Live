package com.krikbuzz.repository;

import com.krikbuzz.entity.CricketMatch;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CricketMatchRepository extends JpaRepository<CricketMatch, String> {
}
