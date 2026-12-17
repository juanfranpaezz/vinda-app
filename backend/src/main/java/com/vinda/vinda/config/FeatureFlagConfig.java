package com.vinda.vinda.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * Feature flag configuration for VINDA platform capabilities.
 *
 * Flags here are infrastructure-complete but commercially dormant — the code is live,
 * the feature is off. Flipped via VPS .env + restart, no redeploy needed.
 */
@Configuration
@Getter
public class FeatureFlagConfig {

    /**
     * Feature flag gate for automated billing — flipped ON via VPS .env when CEO has
     * monotributo + MP prod creds (D2 2026-04-19). Requires restart.
     *
     * When false: createPreapproval() is a no-op and returns null. Card capture and
     * webhook verification still work — only the actual charge creation is gated.
     */
    @Value("${vinda.billing.auto-charge.enabled:false}")
    private boolean autoChargeEnabled;

    /**
     * @return true when automated billing (MP preapproval creation) is active.
     *         Default: false — billing is dormant until CEO enables via env var.
     */
    public boolean isAutoChargeEnabled() {
        return autoChargeEnabled;
    }
}
