package com.example.demo.enrollment;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/enrollment")
@ConditionalOnProperty(prefix = "demo.enrollment", name = "enabled", havingValue = "true")
public class EnrollmentController {

    private final EnrollmentService enrollmentService;

    public EnrollmentController(EnrollmentService enrollmentService) {
        this.enrollmentService = enrollmentService;
    }

    @PostMapping(
            value = "/csr",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public EnrollmentResponse enroll(@RequestBody EnrollmentRequest request) {
        return enrollmentService.issueCertificate(request);
    }

    @PostMapping(
            value = "/bootstrap",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public EnrollmentResponse bootstrap(@RequestBody BootstrapEnrollmentRequest request) {
        return enrollmentService.bootstrapCertificate(request);
    }

    @PostMapping(
            value = "/renew",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public EnrollmentResponse renew(@RequestBody RenewEnrollmentRequest request, HttpServletRequest servletRequest) {
        return enrollmentService.renewCertificate(request, servletRequest);
    }

    @PostMapping(
            value = "/recover",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public EnrollmentResponse recover(@RequestBody RecoverEnrollmentRequest request) {
        return enrollmentService.recoverCertificate(request);
    }

    @PostMapping(
            value = "/activation-codes/issue",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ActivationCodeIssueResponse issueActivationCode(@RequestBody ActivationCodeIssueRequest request) {
        return enrollmentService.issueActivationCode(request);
    }
}
