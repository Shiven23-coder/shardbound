package com.shardbound.content;

/** One thing wrong with the content, and the stage of checks that found it. */
public record ContentProblem(Stage stage, Severity severity, String message) {

    /** An error stops the server from starting; a warning is only logged. */
    public enum Severity { ERROR, WARNING }

    /** The stages of checks, in the order the server runs them. */
    public enum Stage {
        SCHEMA("Content does not match its JSON Schema"),
        DIALOGUE("Dialogue content failed validation"),
        MAPS("Maps failed validation"),
        CUTSCENES("Cutscenes failed validation");

        private final String headline;

        Stage(String headline) {
            this.headline = headline;
        }

        /** What the server says when this stage finds an error. */
        public String headline() {
            return headline;
        }
    }

    public boolean isError() {
        return severity == Severity.ERROR;
    }
}
