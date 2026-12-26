package com.krikbuzz.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "matches")
public class CricketMatch {

    @Id
    @Column(length = 64)
    private String id;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(name = "team_a", nullable = false, length = 80)
    private String teamA;

    @Column(name = "team_a_code", nullable = false, length = 10)
    private String teamACode;

    @Column(name = "team_b", nullable = false, length = 80)
    private String teamB;

    @Column(name = "team_b_code", nullable = false, length = 10)
    private String teamBCode;

    @Column(name = "current_innings", nullable = false)
    private int currentInnings = 1;

    @Column(name = "batting_team_code", nullable = false, length = 10)
    private String battingTeamCode;

    @Column(name = "bowling_team_code", nullable = false, length = 10)
    private String bowlingTeamCode;

    @Column(nullable = false)
    private int runs = 0;

    @Column(nullable = false)
    private int wickets = 0;

    @Column(name = "legal_balls", nullable = false)
    private int legalBalls = 0;

    @Column(nullable = false)
    private int extras = 0;

    @Column(name = "target_runs")
    private Integer targetRuns;

    @Column(name = "innings1_runs")
    private Integer innings1Runs;

    @Column(name = "innings1_wickets")
    private Integer innings1Wickets;

    @Column(name = "innings1_balls")
    private Integer innings1Balls;

    @Column(nullable = false, length = 24)
    private String status = "LIVE";

    @Column(name = "result_text", length = 200)
    private String resultText;

    @Column(name = "last_seq", nullable = false)
    private long lastSeq = 0L;

    @Column(name = "match_cycle", nullable = false)
    private int matchCycle = 1;

    @Column(name = "striker_name", length = 80)
    private String strikerName;

    @Column(name = "non_striker_name", length = 80)
    private String nonStrikerName;

    @Column(name = "current_bowler_name", length = 80)
    private String currentBowlerName;

    @Column(name = "completed_ticks", nullable = false)
    private int completedTicks = 0;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getTeamA() { return teamA; }
    public void setTeamA(String teamA) { this.teamA = teamA; }

    public String getTeamACode() { return teamACode; }
    public void setTeamACode(String teamACode) { this.teamACode = teamACode; }

    public String getTeamB() { return teamB; }
    public void setTeamB(String teamB) { this.teamB = teamB; }

    public String getTeamBCode() { return teamBCode; }
    public void setTeamBCode(String teamBCode) { this.teamBCode = teamBCode; }

    public int getCurrentInnings() { return currentInnings; }
    public void setCurrentInnings(int currentInnings) { this.currentInnings = currentInnings; }

    public String getBattingTeamCode() { return battingTeamCode; }
    public void setBattingTeamCode(String battingTeamCode) { this.battingTeamCode = battingTeamCode; }

    public String getBowlingTeamCode() { return bowlingTeamCode; }
    public void setBowlingTeamCode(String bowlingTeamCode) { this.bowlingTeamCode = bowlingTeamCode; }

    public int getRuns() { return runs; }
    public void setRuns(int runs) { this.runs = runs; }

    public int getWickets() { return wickets; }
    public void setWickets(int wickets) { this.wickets = wickets; }

    public int getLegalBalls() { return legalBalls; }
    public void setLegalBalls(int legalBalls) { this.legalBalls = legalBalls; }

    public int getExtras() { return extras; }
    public void setExtras(int extras) { this.extras = extras; }

    public Integer getTargetRuns() { return targetRuns; }
    public void setTargetRuns(Integer targetRuns) { this.targetRuns = targetRuns; }

    public Integer getInnings1Runs() { return innings1Runs; }
    public void setInnings1Runs(Integer innings1Runs) { this.innings1Runs = innings1Runs; }

    public Integer getInnings1Wickets() { return innings1Wickets; }
    public void setInnings1Wickets(Integer innings1Wickets) { this.innings1Wickets = innings1Wickets; }

    public Integer getInnings1Balls() { return innings1Balls; }
    public void setInnings1Balls(Integer innings1Balls) { this.innings1Balls = innings1Balls; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getResultText() { return resultText; }
    public void setResultText(String resultText) { this.resultText = resultText; }

    public long getLastSeq() { return lastSeq; }
    public void setLastSeq(long lastSeq) { this.lastSeq = lastSeq; }

    public int getMatchCycle() { return matchCycle; }
    public void setMatchCycle(int matchCycle) { this.matchCycle = matchCycle; }

    public String getStrikerName() { return strikerName; }
    public void setStrikerName(String strikerName) { this.strikerName = strikerName; }

    public String getNonStrikerName() { return nonStrikerName; }
    public void setNonStrikerName(String nonStrikerName) { this.nonStrikerName = nonStrikerName; }

    public String getCurrentBowlerName() { return currentBowlerName; }
    public void setCurrentBowlerName(String currentBowlerName) { this.currentBowlerName = currentBowlerName; }

    public int getCompletedTicks() { return completedTicks; }
    public void setCompletedTicks(int completedTicks) { this.completedTicks = completedTicks; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
