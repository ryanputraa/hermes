package io.github.ryanputraa.hermes.capture;

/** One header line as it arrived. Kept as a list so repeated headers and their order survive. */
public record Header(String name, String value) {}
