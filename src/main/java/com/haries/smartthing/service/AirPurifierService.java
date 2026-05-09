package com.haries.smartthing.service;

import com.haries.smartthing.client.SmartThingsClient;
import com.haries.smartthing.client.SmartThingsClient.Device;
import com.haries.smartthing.config.SmartThingsProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

@Service
public class AirPurifierService {

    private static final Logger log = LoggerFactory.getLogger(AirPurifierService.class);
    private static final String SWITCH_CAPABILITY = "switch";

    private final SmartThingsClient client;
    private final SmartThingsProperties props;

    private volatile String resolvedDeviceId;

    public AirPurifierService(SmartThingsClient client, SmartThingsProperties props) {
        this.client = client;
        this.props = props;
    }

    public List<Device> listAllDevices() {
        return client.listDevices();
    }

    public boolean isOn() {
        return client.getStatus(deviceId()).isSwitchOn();
    }

    public void turnOn() {
        client.executeCommand(deviceId(), SWITCH_CAPABILITY, "on");
    }

    public void turnOff() {
        client.executeCommand(deviceId(), SWITCH_CAPABILITY, "off");
    }

    private String deviceId() {
        String cached = resolvedDeviceId;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (resolvedDeviceId != null) {
                return resolvedDeviceId;
            }
            resolvedDeviceId = resolveDeviceId();
            log.info("Resolved air purifier deviceId: {}", resolvedDeviceId);
            return resolvedDeviceId;
        }
    }

    private String resolveDeviceId() {
        if (props.airPurifierDeviceId() != null && !props.airPurifierDeviceId().isBlank()) {
            return props.airPurifierDeviceId();
        }
        String label = Objects.requireNonNullElse(props.airPurifierLabel(), "공기청정기");
        return client.listDevices().stream()
                .filter(d -> label.equals(d.label()))
                .map(Device::deviceId)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "No device found with label '" + label + "'. "
                                + "Hit GET /api/devices to see what's registered on your account."));
    }
}
