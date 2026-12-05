package com.greg.golf.error;

public class RoundNotApplicableForTournamentException extends RuntimeException {

    public RoundNotApplicableForTournamentException(String reason) {
        super(reason);
    }
}
