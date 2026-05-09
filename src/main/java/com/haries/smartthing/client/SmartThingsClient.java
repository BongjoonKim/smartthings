package com.haries.smartthing.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.util.List;

@Component
public class SmartThingsClient {

    private final WebClient webClient;

    public SmartThingsClient(WebClient smartThingsWebClient) {
        this.webClient = smartThingsWebClient;
    }

    public List<Device> listDevices() {
        try {
            DeviceList response = webClient.get()
                    .uri("/devices")
                    .retrieve()
                    .bodyToMono(DeviceList.class)
                    .block();
            return response == null ? List.of() : response.items();
        } catch (WebClientResponseException e) {
            throw wrap(e, "Failed to list devices");
        }
    }

    public DeviceStatus getStatus(String deviceId) {
        try {
            return webClient.get()
                    .uri("/devices/{id}/status", deviceId)
                    .retrieve()
                    .bodyToMono(DeviceStatus.class)
                    .block();
        } catch (WebClientResponseException e) {
            throw wrap(e, "Failed to get status for device " + deviceId);
        }
    }

    public void executeCommand(String deviceId, String capability, String command) {
        CommandRequest body = new CommandRequest(List.of(
                new CommandRequest.Command("main", capability, command)
        ));
        try {
            webClient.post()
                    .uri("/devices/{id}/commands", deviceId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .toBodilessEntity()
                    .block();
        } catch (WebClientResponseException e) {
            throw wrap(e, "Failed to execute %s.%s on device %s".formatted(capability, command, deviceId));
        }
    }

    private SmartThingsApiException wrap(WebClientResponseException e, String message) {
        int status = e.getStatusCode().value();
        return new SmartThingsApiException(status, message + " (HTTP " + status + ")", e);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DeviceList(List<Device> items) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Device(
            String deviceId,
            String label,
            List<DeviceComponent> components
    ) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record DeviceComponent(String id, List<Capability> capabilities) {}

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record Capability(String id, String version) {}
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DeviceStatus(Components components) {

        public boolean isSwitchOn() {
            if (components == null || components.main() == null
                    || components.main().switchCapability() == null
                    || components.main().switchCapability().switchValue() == null) {
                return false;
            }
            return "on".equalsIgnoreCase(components.main().switchCapability().switchValue().value());
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record Components(Main main) {}

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record Main(
                @com.fasterxml.jackson.annotation.JsonProperty("switch") SwitchCapability switchCapability
        ) {}

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record SwitchCapability(
                @com.fasterxml.jackson.annotation.JsonProperty("switch") SwitchValue switchValue
        ) {}

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record SwitchValue(String value) {}
    }

    public record CommandRequest(List<Command> commands) {
        public record Command(String component, String capability, String command) {}
    }
}
