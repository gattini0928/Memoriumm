package com.memoriumm.utils;

import com.memoriumm.entities.Memory;
import com.memoriumm.entities.User;
import com.memoriumm.enums.PrivacyTypes;

import java.util.UUID;

public class MemoryAccess {

    public static boolean canViewMemory(Memory memory, UUID viewerID) {

        User author = memory.getUser();

        if (author.getUuid().equals(viewerID)) {
            return true;
        }

        if (memory.getVisibility() != PrivacyTypes.PUBLIC) {
            return false;
        }

        if (author.getPrivacy() == PrivacyTypes.PUBLIC) {
            return true;
        }

        return author.getFollowers().stream()
                .anyMatch(follower -> follower.getUuid().equals(viewerID));
    }
}
