package com.greg.golf.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@Data
@Entity
@Table(name = "tournament_team_player")
public class TournamentTeamPlayer {

	@Id
	@Column(name = "id")
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ToString.Exclude
	@EqualsAndHashCode.Exclude
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "tournament_team_id", nullable = false)
	private TournamentTeam team;

	@Column(name = "tournament_id", nullable = false)
	private Long tournamentId;

	@Column(name = "player_id", nullable = false)
	private Long playerId;

	@EqualsAndHashCode.Exclude
	@Column(name = "nick")
	private String nick;

	@EqualsAndHashCode.Exclude
	@Column(name = "player_order", nullable = false)
	private Integer playerOrder;
}