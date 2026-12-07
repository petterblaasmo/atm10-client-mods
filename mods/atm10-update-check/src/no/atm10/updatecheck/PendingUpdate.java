package no.atm10.updatecheck;

record PendingUpdate(String version, int installs, int removals, boolean canUpdateInBackground) {
    String describe() {
        return "%s has %d to install, %d to remove (%s)".formatted(version, installs, removals,
                canUpdateInBackground ? "background updater manages this instance" : "manual update needed");
    }
}
