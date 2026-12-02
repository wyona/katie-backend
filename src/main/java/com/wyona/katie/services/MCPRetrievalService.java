package com.wyona.katie.services;

import com.wyona.katie.answers.OpenERZ;
import com.wyona.katie.models.*;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Slf4j
@Service
public class MCPRetrievalService {

    @Autowired
    private JwtService jwtService;
    @Autowired
    private XMLService xmlService;
    @Autowired
    private AuthenticationService authenticationService;
    @Autowired
    private QuestionAnsweringService qaService;
    @Autowired
    private ContextService domainService;

    @Tool(
            name = "katie_text_search",
            description = "Find relevant content by natural language query"
    )
    public List<ResponseAnswer> findRelevantContent(
            @ToolParam(description = "The question to search for", required = true) String question
            //@ToolParam(description = "The Katie knowledge base Id", required = false) String domainId
    ) throws Exception {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String domainId = getDomainId(authentication);
        // Make sure access token has claim "sub" with username as value (e.g. "superadmin")
        //String userId = authenticationService.getUserId();
        //if (!xmlService.isUserMemberOfDomain(userId, domainId)) {
        //    throw new Exception("User '" + userId + "' is not member of domain '" + domainId + "'!");
        //}
        //log.info("Finding relevant content for question '" + question + "' of user '" + userId + "' inside domain '" + domainId + "' ...");

        log.info("Finding relevant content for question '" + question + "' inside domain '" + domainId + "' ...");


        // Make sure access token has claim "scope" and claim "endpoint"
        /*
        {
          "privateClaims": {
            "did": "26cf31c2-8cb6-4e7e-9552-1c1f9f1ed035",
            "scope":"search",
            "endpoint":"/mcp"
          }
        }
        */
        String jwtToken = getJwtToken(authentication);
        if (!domainService.isAuthorized(domainId, jwtToken, "/mcp", jwtService.SCOPE_SEARCH)) {
            String msg = "Not authorized to search domain '\" + domainId + \"' using MCP!";
            log.warn(msg);
            throw new Exception(msg);
        }

        Context domain = xmlService.parseContextConfig(domainId);
        if (domain.getAnswersGenerallyProtected()) {
            String msg = "The answers of the domain '" + domainId + "' are generally protected!";
            log.warn(msg);
            throw new Exception(msg);
        }

        if (question.trim().length() == 0) {
            log.warn("No question provided!");
            throw new Exception("Please make sure to provide a question");
        } else {
            log.info("Get answers from domain/corpus '" +domain.getName() + "' (" + domainId + ") for query '" + question + "' ...");
        }

        try {
            boolean checkAuthorization = true;
            List<String> classifications = new ArrayList<String>();
            String messageId = null; // TODO
            String channelRequestId = null; // TODO
            boolean includeFeedbackLinks = false;
            ContentType answerContentType = null;
            String remoteAddress = null; // getRemoteAddress(request);
            java.util.List<ResponseAnswer> responseAnswers = qaService.getAnswers(question, null, false, classifications, messageId, domain, new Date(), remoteAddress, ChannelType.UNDEFINED, channelRequestId, 10, 0, checkAuthorization, answerContentType, Language.en, includeFeedbackLinks, false, false);
            return responseAnswers;

            /*
            List<String> results = new ArrayList<>();
            results.add("Dummy answer");
            for (ResponseAnswer answer : responseAnswers) {
                //log.info("Answer: " + answer.getAnswer());
                results.add(answer.getAnswer());
            }
            return results;
            */
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            throw new Exception("Getting answers for domain '" + domain.getName() + "' failed!");
        }
    }

    /**
     * Get the dates for the city of Zurich’s paper and cardboard collection.
     * @param zipCode Swiss ZIP code within the city of Zurich (e.g. 8044, 8003, 8032).
     * @return A list of upcoming paper and cardboard collection dates
     */
    @Tool(
            name = "katie_paper_cardboard_collection_city_of_zurich",
            description = "Get the dates for the city of Zurich’s paper and cardboard collection."
    )
    public List<String> getPapierKartonSammlungDatesCityOfZurich(
            @ToolParam(description = "Swiss ZIP code within the city of Zurich (e.g. 8044, 8003, 8032).", required = true) Integer zipCode,
            @ToolParam(description = "Type of waste, either 'cardboard' or 'paper'", required = true) String wasteType
    ) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof AnonymousAuthenticationToken) {
            log.info("Allow anonynmous access.");
        }
        log.info("Get the paper and cardboard collection dates for ZIP code " + zipCode + " in the city of Zurich.");
        OpenERZ openERZ = new OpenERZ();
        List<Date> dates = openERZ.getDates(zipCode.toString(), wasteType);
        List<String> datesAsString = new ArrayList<>();
        for (Date date : dates) {
            datesAsString.add(date.toString());
        }

        return datesAsString;
    }

    /**
     * Get domain id from access token
     * @return domain id contained by access token (claim: did)
     */
    private String getDomainId(Authentication authentication) throws Exception {
        if (authentication instanceof BearerTokenAuthenticationToken) {
            BearerTokenAuthenticationToken bearerToken = (BearerTokenAuthenticationToken) authentication;
            //log.debug("Bearer token: " + bearerToken.getToken());
            if (jwtService.isJWTValid(bearerToken.getToken(), null)) {
                log.info("Bearer Token is valid");
                throw new Exception("Bearer Token is valid, but otherwise not implemented");
            } else {
                log.warn("Bearer Token is not valid!");
                throw new Exception("Bearer token invalid!");
            }
        } else if (authentication instanceof JwtAuthenticationToken) {
            String tokenValue = getJwtToken(authentication);
            //log.debug("JWT token: " + tokenValue);
            if (jwtService.isJWTValid(tokenValue, null)) {
                log.info("JWT Token is valid. Expire date: " + new Date(jwtService.getJWTExpirationTime(tokenValue)));
                String domainId = jwtService.getJWTClaimValue(tokenValue, jwtService.JWT_CLAIM_DOMAIN_ID);
                if (domainId == null) {
                    throw new Exception("Access token does not contain a domain Id (" + jwtService.JWT_CLAIM_DOMAIN_ID + ")!");
                }
                //String username = jwtService.getJWTSubject(tokenValue);
                //authenticationService.login(username, null);
                return domainId;
            } else {
                log.warn("JWT Token is not valid!");
                throw new Exception("Access token invalid!");
            }
        } else if (authentication instanceof AnonymousAuthenticationToken) {
            log.warn("Anonymous access not allowed!");
            throw new Exception("Anonymous access not allowed!");
        } else {
            //Object principal = authentication.getPrincipal();
            //log.info("Authentication principal : " + principal);
            log.warn("Authentication " + authentication + " not implemented!");
            throw new Exception("Authentication " + authentication + " not implemented!");
        }
    }

    /**
     * Get JWT token value
     */
    private String getJwtToken(Authentication authentication) {
        JwtAuthenticationToken jwtToken = (JwtAuthenticationToken) authentication;
        String tokenValue = jwtToken.getToken().getTokenValue();
        return tokenValue;
    }
}

