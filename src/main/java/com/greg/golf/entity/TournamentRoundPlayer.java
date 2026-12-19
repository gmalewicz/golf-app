package com.greg.golf.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * Details of a team player in a team round of a tournament (Four Ball Stroke Play): tee, WHS, course and playing
 * handicap used for the round.
 */
@Data
@Entity
@Table(name = "tournament_round_player")
public class TournamentRoundPlayer {

	@JsonIgnore
	@Id
	@Column(name = "id")
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ToString.Exclude
	@EqualsAndHashCode.Exclude
	@JsonIgnore
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "tournament_round_id", nullable = false)
	private TournamentRound tournamentRound;

	@Column(name = "player_id", nullable = false)
	private Long playerId;

	@Column(name = "position", nullable = false)
	private Integer position;

	@Column(name = "tee")
	private String tee;

	@Column(name = "whs", nullable = false)
	private Float whs;

	@Column(name = "course_hcp", nullable = false)
	private Integer courseHcp;

	@Column(name = "playing_hcp", nullable = false)
	private Integer playingHcp;
}
