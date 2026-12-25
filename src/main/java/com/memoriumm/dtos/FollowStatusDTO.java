package com.memoriumm.dtos;

import java.util.Set;
import java.util.UUID;

public record FollowStatusDTO(
        Set<UUID> following,
        Set<UUID> requested
) {
}
