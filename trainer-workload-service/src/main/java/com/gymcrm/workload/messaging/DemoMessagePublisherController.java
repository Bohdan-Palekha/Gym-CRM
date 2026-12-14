package com.gymcrm.workload.messaging;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import tools.jackson.databind.JsonNode;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

//demo class for DLQ demo
//ActiveMQ web console's send and ActiveMQ's rest message api have no way to attach a serviceAuthToken or payloadType to a message
//so they cannot reach TrainerWorkloadUpdateListener validation/auth check, message sent is missing payloadType and fails conversion
//has a ROLE_SERVICE requirement
@Slf4j
@RestController
@RequestMapping("/api/trainer-workloads/_demo")
@Profile({"local", "dev"})
public class DemoMessagePublisherController {

    //must match TrainerWorkloadUpdateListener's SERVICE_AUTH_TOKEN_PROPERTY and JmsConfig's PAYLOAD_TYPE_ID
    private static final String SERVICE_AUTH_TOKEN_PROPERTY = "serviceAuthToken";
    private static final String PAYLOAD_TYPE_PROPERTY = "payloadType";
    private static final String PAYLOAD_TYPE_ID = "TrainerWorkloadRequest";

    private final JmsTemplate jmsTemplate;
    private final String destination;

    public DemoMessagePublisherController(
            JmsTemplate jmsTemplate,
            @Value("${trainer-workload.jms.destination.workload-updates:trainer-workload.updates}")
            String destination) {
        this.jmsTemplate = jmsTemplate;
        this.destination = destination;
    }

    @Operation(
            summary = "Publish a hand-crafted message to the workload queue (DLQ demo)",
            description = "The body is sent AS IS, so it must be a complete TrainerWorkloadRequest or the consumer rejects it: "
                    + "the field is named `isActive` (not `active`), and a missing or null `isActive`, `trainingDuration`, "
                    + "`trainingDate` or `actionType` fails conversion and ends in the dead-letter queue. That is what this endpoint "
                    + "is for, but a typo here looks exactly like a bug in the consumer. Add an `eventId` (a UUID) to make "
                    + "re-sending the same message idempotent; without one every send is applied.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    examples = @ExampleObject(name = "valid message", value = """
                            {
                              "trainerUsername": "john.smith",
                              "trainerFirstName": "John",
                              "trainerLastName": "Smith",
                              "isActive": true,
                              "trainingDate": "2026-03-01",
                              "trainingDuration": 60,
                              "actionType": "ADD"
                            }"""))))
    @PostMapping(value = "/publish-raw-message", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> publishRawMessage(
            @RequestBody JsonNode body,
            @RequestHeader(name = "X-Simulated-Auth-Token", required = false) String simulatedAuthToken) {
        log.info("Demo: publishing a hand-crafted message to '{}' (simulated auth token present: {})",
                destination, simulatedAuthToken != null);
        jmsTemplate.convertAndSend(destination, body, enrich(simulatedAuthToken));
        return ResponseEntity.accepted().build();
    }

    private org.springframework.jms.core.MessagePostProcessor enrich(String simulatedAuthToken) {
        return (Message message) -> {
            setPayloadType(message);
            setSimulatedAuthToken(message, simulatedAuthToken);
            return message;
        };
    }

    private void setPayloadType(Message message) throws JMSException {
        //forced to the correct value regardless of type of the request body deserialized to
        //JsonNode isn't a TrainerWorkloadRequest, converter's automatic type-id stamping gets this wrong
        message.setStringProperty(PAYLOAD_TYPE_PROPERTY, PAYLOAD_TYPE_ID);
    }

    private void setSimulatedAuthToken(Message message, String simulatedAuthToken) throws JMSException {
        if (simulatedAuthToken != null) {
            message.setStringProperty(SERVICE_AUTH_TOKEN_PROPERTY, simulatedAuthToken);
        }
    }
}