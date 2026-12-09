/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */
package net.es.nsi.dds.dao;

import net.es.nsi.dds.provider.Source;

/**
 *
 * @author hacksaw
 */
public abstract class DdsProfile {
    // The holder of our configuration.
    private DdsConfiguration configReader;

    public DdsProfile(DdsConfiguration configReader) {
        this.configReader = configReader;
    }

    public abstract String getDirectory();

    /**
     * @return The source reported for documents read back from the directory at startup.
     */
    public abstract Source getSource();

    public DdsConfiguration getConfiguration() {
        return configReader;
    }

    public long getExpiryInterval() {
        return configReader.getExpiryInterval();
    }

    public String getBaseURL() {
        return configReader.getBaseURL();
    }
}
