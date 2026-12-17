package io.github.ryanputraa.hermes.forward;

/** Published after each try at sending a request on, and once more when forwarding of it is over. */
public record DeliveryRecorded(long requestId) {}
