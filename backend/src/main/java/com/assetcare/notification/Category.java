package com.assetcare.notification;

/** emailByDefault is off where the event already sends its own message, or would be noisy. */
enum Category {
    WARRANTY(true), MAINTENANCE(true), DOCUMENT(true), RECALL(true), REPAIR(false), TRANSFER(false), BUSINESS(false);

    final boolean emailByDefault;

    Category(boolean emailByDefault) {
        this.emailByDefault = emailByDefault;
    }
}
