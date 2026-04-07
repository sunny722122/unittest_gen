package com.aitest.project.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

@Service
@Slf4j
public class OsDetectionService {

    public String getOperatingSystem() {
        String os = System.getProperty("os.name").toLowerCase();

        if (os.contains("win")) {
            return "Windows";
        } else if (os.contains("nix") || os.contains("nux") || os.contains("aix")) {
            return "Linux/Unix";
        } else if (os.contains("mac")) {
            return "macOS";
        } else {
            return "Unknown";
        }
    }

    public boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("win");
    }

    public boolean isLinux() {
        String os = System.getProperty("os.name").toLowerCase();
        return os.contains("nix") || os.contains("nux") || os.contains("aix");
    }

    public boolean isMac() {
        return System.getProperty("os.name").toLowerCase().contains("mac");
    }
}