package com.packmaster.forge;

import com.packmaster.common.audit.AuditorRegistry;
import com.packmaster.common.audit.auditors.*;

public final class AuditorRegistration {

    private AuditorRegistration() {}

    public static void registerAll() {
        AuditorRegistry.register(new SkillGateAuditor());
        AuditorRegistry.register(new TreasureBagAuditor());
        AuditorRegistry.register(new ArmorSetAuditor());
        AuditorRegistry.register(new TagAuditor());
        AuditorRegistry.register(new TooltipSyncAuditor());
        AuditorRegistry.register(new LegacyContentAuditor());
        AuditorRegistry.register(new ModVersionAuditor());
    }
}
