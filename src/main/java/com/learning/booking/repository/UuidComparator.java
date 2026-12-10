package com.learning.booking.repository;

import java.util.UUID;

public class UuidComparator {
    static int compare(UUID first, UUID second) {
        int compareMostSignificant = Long.compareUnsigned(
                first.getMostSignificantBits(),  second.getMostSignificantBits()
        );
        if (compareMostSignificant != 0) {
            return compareMostSignificant;
        }

        return Long.compareUnsigned(first.getLeastSignificantBits(), second.getLeastSignificantBits());
    }
}
