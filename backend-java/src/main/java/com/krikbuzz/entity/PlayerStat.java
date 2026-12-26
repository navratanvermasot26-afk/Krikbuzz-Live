package com.krikbuzz.entity;

import jakarta.persistence.*;

@Entity
@Table(
    name = "player_stats",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_player_stat_cycle_innings", columnNames = {"match_id", "match_cycle", "innings", "player_name"})
    },
    indexes = {
        @Index(name = "idx_player_stats_match", columnList = "match_id, match_cycle, innings")
    }
)
public class PlayerStat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;

    @Column(name = "match_cycle", nullable = false)
    private int matchCycle;

    @Column(nullable = false)
    private int innings;

    @Column(name = "player_name", nullable = false, length = 80)
    private String playerName;

    @Column(name = "team_code", nullable = false, length = 10)
    private String teamCode;

    @Column(name = "player_role", nullable = false, length = 20)
    private String playerRole; // BATTER, ALLROUNDER, BOWLER

    @Column(name = "batting_order", nullable = false)
    private int battingOrder;

    @Column(nullable = false)
    private int runs = 0;

    @Column(name = "balls_faced", nullable = false)
    private int ballsFaced = 0;

    @Column(nullable = false)
    private int fours = 0;

    @Column(nullable = false)
    private int sixes = 0;

    @Column(name = "is_out", nullable = false)
    private boolean out = false;

    @Column(name = "dismissal_text", length = 120)
    private String dismissalText;

    @Column(name = "bowling_balls", nullable = false)
    private int bowlingBalls = 0;

    @Column(name = "runs_conceded", nullable = false)
    private int runsConceded = 0;

    @Column(name = "wickets_taken", nullable = false)
    private int wicketsTaken = 0;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getMatchId() { return matchId; }
    public void setMatchId(String matchId) { this.matchId = matchId; }

    public int getMatchCycle() { return matchCycle; }
    public void setMatchCycle(int matchCycle) { this.matchCycle = matchCycle; }

    public int getInnings() { return innings; }
    public void setInnings(int innings) { this.innings = innings; }

    public String getPlayerName() { return playerName; }
    public void setPlayerName(String playerName) { this.playerName = playerName; }

    public String getTeamCode() { return teamCode; }
    public void setTeamCode(String teamCode) { this.teamCode = teamCode; }

    public String getPlayerRole() { return playerRole; }
    public void setPlayerRole(String playerRole) { this.playerRole = playerRole; }

    public int getBattingOrder() { return battingOrder; }
    public void setBattingOrder(int battingOrder) { this.battingOrder = battingOrder; }

    public int getRuns() { return runs; }
    public void setRuns(int runs) { this.runs = runs; }

    public int getBallsFaced() { return ballsFaced; }
    public void setBallsFaced(int ballsFaced) { this.ballsFaced = ballsFaced; }

    public int getFours() { return fours; }
    public void setFours(int fours) { this.fours = fours; }

    public int getSixes() { return sixes; }
    public void setSixes(int sixes) { this.sixes = sixes; }

    public boolean isOut() { return out; }
    public void setOut(boolean out) { this.out = out; }

    public String getDismissalText() { return dismissalText; }
    public void setDismissalText(String dismissalText) { this.dismissalText = dismissalText; }

    public int getBowlingBalls() { return bowlingBalls; }
    public void setBowlingBalls(int bowlingBalls) { this.bowlingBalls = bowlingBalls; }

    public int getRunsConceded() { return runsConceded; }
    public void setRunsConceded(int runsConceded) { this.runsConceded = runsConceded; }

    public int getWicketsTaken() { return wicketsTaken; }
    public void setWicketsTaken(int wicketsTaken) { this.wicketsTaken = wicketsTaken; }
}
