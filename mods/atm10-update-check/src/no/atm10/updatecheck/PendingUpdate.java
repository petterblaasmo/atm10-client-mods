package no.atm10.updatecheck;

record PendingUpdate(String version, int installs, int removals, boolean backgroundUpdaterInstalled) {
    String describe() {
        return "%s has %d to install, %d to remove (background updater %s)".formatted(
                version, installs, removals, backgroundUpdaterInstalled ? "installed" : "missing");
    }
}
