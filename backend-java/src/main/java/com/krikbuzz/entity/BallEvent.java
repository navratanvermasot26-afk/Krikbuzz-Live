package com.krikbuzz.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(
    name = "ball_events",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_ball_match_seq", columnNames = {"match_id", "seq"})
    },
    indexes = {
        @Index(name = "idx_ball_match_seq", columnList = "match_id, seq"),
        @Index(name = "idx_ball_match_cycle_innings_over", columnList = "match_id, match_cycle, innings, over_number")
    }
)
public class BallEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(nullable = false)
    private long seq;

    @Column(name = "match_cycle", nullable = false)
    private int matchCycle;

    @Column(nullable = false)
    private int innings;

    @Column(name = "over_number", nullable = false)
    private int overNumber;

    @Column(name = "ball_in_over", nullable = false)
    private int ballInOver;

    @Column(name = "legal_ball_number", nullable = false)
    private int legalBallNumber;

    @Column(nullable = false, length = 80)
    private String batter;

    @Column(name = "non_striker", nullable = false, length = 80)
    private String nonStriker;

    @Column(nullable = false, length = 80)
    private String bowler;

    @Column(nullable = false)
    private int runs;

    @Column(name = "runs_off_bat", nullable = false)
    private int runsOffBat;

    @Column(nullable = false)
    private int extras;

    @Column(name = "extra_type", length = 20)
    private String extraType;

    @Column(nullable = false)
    private boolean legal;

    @Column(nullable = false)
    private boolean wicket;

    @Column(name = "wicket_type", length = 30)
    private String wicketType;

    @Column(name = "dismissed_batter", length = 80)
    private String dismissedBatter;

    @Column(name = "batting_team", nullable = false, length = 10)
    private String battingTeam;

    @Column(name = "bowling_team", nullable = false, length = 10)
    private String bowlingTeam;

    @Column(name = "team_runs", nullable = false)
    private int teamRuns;

    @Column(name = "team_wickets", nullable = false)
    private int teamWickets;

    @Column(name = "overs_display", nullable = false, length = 16)
    private String oversDisplay;

    @Column(name = "run_rate", nullable = false)
    private double runRate;

    @Column(length = 500)
    private String commentary;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getMatchId() { return matchId; }
    public void setMatchId(String matchId) { this.matchId = matchId; }

    public long getSeq() { return seq; }
    public void setSeq(long seq) { this.seq = seq; }

    public int getMatchCycle() { return matchCycle; }
    public void setMatchCycle(int matchCycle) { this.matchCycle = matchCycle; }

    public int getInnings() { return innings; }
    public void setInnings(int innings) { this.innings = innings; }

    public int getOverNumber() { return overNumber; }
    public void setOverNumber(int overNumber) { this.overNumber = overNumber; }

    public int getBallInOver() { return ballInOver; }
    public void setBallInOver(int ballInOver) { this.ballInOver = ballInOver; }

    public int getLegalBallNumber() { return legalBallNumber; }
    public void setLegalBallNumber(int legalBallNumber) { this.legalBallNumber = legalBallNumber; }

    public String getBatter() { return batter; }
    public void setBatter(String batter) { this.batter = batter; }

    public String getNonStriker() { return nonStriker; }
    public void setNonStriker(String nonStriker) { this.nonStriker = nonStriker; }

    public String getBowler() { return bowler; }
    public void setBowler(String bowler) { this.bowler = bowler; }

    public int getRuns() { return runs; }
    public void setRuns(int runs) { this.runs = runs; }

    public int getRunsOffBat() { return runsOffBat; }
    public void setRunsOffBat(int runsOffBat) { this.runsOffBat = runsOffBat; }

    public int getExtras() { return extras; }
    public void setExtras(int extras) { this.extras = extras; }

    public String getExtraType() { return extraType; }
    public void setExtraType(String extraType) { this.extraType = extraType; }

    public boolean isLegal() { return legal; }
    public void setLegal(boolean legal) { this.legal = legal; }

    public boolean isWicket() { return wicket; }
    public void setWicket(boolean wicket) { this.wicket = wicket; }

    public String getWicketType() { return wicketType; }
    public void setWicketType(String wicketType) { this.wicketType = wicketType; }

    public String getDismissedBatter() { return dismissedBatter; }
    public void setDismissedBatter(String dismissedBatter) { this.dismissedBatter = dismissedBatter; }

    public String getBattingTeam() { return battingTeam; }
    public void setBattingTeam(String battingTeam) { this.battingTeam = battingTeam; }

    public String getBowlingTeam() { return bowlingTeam; }
    public void setBowlingTeam(String bowlingTeam) { this.bowlingTeam = bowlingTeam; }

    public int getTeamRuns() { return teamRuns; }
    public void setTeamRuns(int teamRuns) { this.teamRuns = teamRuns; }

    public int getTeamWickets() { return teamWickets; }
    public void setTeamWickets(int teamWickets) { this.teamWickets = teamWickets; }

    public String getOversDisplay() { return oversDisplay; }
    public void setOversDisplay(String oversDisplay) { this.oversDisplay = oversDisplay; }

    public double getRunRate() { return runRate; }
    public void setRunRate(double runRate) { this.runRate = runRate; }

    public String getCommentary() { return commentary; }
    public void setCommentary(String commentary) { this.commentary = commentary; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
