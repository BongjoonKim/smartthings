package com.haries.smartthing.controller;

import com.haries.smartthing.client.SmartThingsClient.Device;
import com.haries.smartthing.service.AirPurifierService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AirPurifierController {

    private final AirPurifierService service;

    public AirPurifierController(AirPurifierService service) {
        this.service = service;
    }

    @GetMapping("/devices")
    public List<Device> listDevices() {
        return service.listAllDevices();
    }

    @GetMapping("/purifier/status")
    public Map<String, Boolean> status() {
        return Map.of("on", service.isOn());
    }

    @PostMapping("/purifier/on")
    public Map<String, String> turnOn() {
        service.turnOn();
        return Map.of("status", "ACCEPTED", "command", "on");
    }

    @PostMapping("/purifier/off")
    public Map<String, String> turnOff() {
        service.turnOff();
        return Map.of("status", "ACCEPTED", "command", "off");
    }
}
