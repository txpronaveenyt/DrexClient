package space.drexclient.launcher.modding.modpacks.models;

import org.jetbrains.annotations.Nullable;

/**
 * Search filters, passed to APIs
 */
public class SearchFilters {
    public boolean isModpack;
    public String name;
    public int modLoaderType;
    @Nullable public String mcVersion;

}
