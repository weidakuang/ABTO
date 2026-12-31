package com.abto.client;

/** Native configuration data can be committed once before the server's spawn wait. */
public interface ConfigurationPreload {
    boolean abto$prepareRegistries();
}
