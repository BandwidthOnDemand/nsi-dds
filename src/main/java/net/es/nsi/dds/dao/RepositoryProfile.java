package net.es.nsi.dds.dao;

import net.es.nsi.dds.provider.Source;

/**
 * A simple bean facade to the full DDS profile object used to initialize a
 * document cache object with a document repository profile.
 * 
 * @author hacksaw
 */
public class RepositoryProfile extends DdsProfile {

    public RepositoryProfile(DdsConfiguration configReader) {
        super(configReader);
    }

    @Override
    public String getDirectory() {
        return getConfiguration().getRepository();
    }

    @Override
    public Source getSource() {
        return Source.REPOSITORY;
    }
}
