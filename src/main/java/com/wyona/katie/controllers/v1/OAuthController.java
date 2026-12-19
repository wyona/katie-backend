package com.wyona.katie.controllers.v1;

import com.fasterxml.jackson.databind.JsonNode;
import com.wyona.katie.integrations.msteams.services.MicrosoftAuthorizationService;
import com.wyona.katie.models.OAuthRegisterBody;
import com.wyona.katie.models.User;
import com.wyona.katie.models.Username;
import com.wyona.katie.services.AuthenticationService;
import com.wyona.katie.services.ContextService;
import com.wyona.katie.services.IAMService;
import com.wyona.katie.services.JwtService;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * OAuth controller
 */
@Slf4j
@Tag(name = "OAuth Controller v1", description = "Endpoints for OAuth")
@RestController
public class OAuthController {

    @Value("${new.context.mail.body.host}")
    private String defaultHostnameMailBody;

    @Value("${iam.oauth.auth}")
    private String iamOAuthAuthURL;

    @Value("${ms.client.id}")
    private String msClientId;

    @Value("${iam.oauth.token}")
    private String iamOAuthTokenURL;

    @Value("${iam.oauth.userinfo}")
    private String iamOAuthUserinfoURL;

    @Value("${iam.oauth.client.secret}")
    private String iamOAuthClientSecret;

    @Value("${iam.oauth.scope}")
    private String iamOAuthScope;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private AuthenticationService authenticationService;

    @Autowired
    private ContextService domainService;

    @Autowired
    private IAMService iamService;

    @Autowired
    MicrosoftAuthorizationService microsoftAuthorizationService;

    private final String KATIE_PREFIX = "_katie_";

    /**
     * Registers a new OAuth 2.0 client application dynamically and returns client credentials
     */
    @PostMapping(value = "/register",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary="Registers a new OAuth 2.0 client application dynamically and returns client credentials")
    public ResponseEntity<?> register(
            @RequestBody OAuthRegisterBody oAuthRegisterBody,
            HttpServletRequest request,
            HttpServletResponse response) {

        log.info("Client name: " + oAuthRegisterBody.getClient_name());
        log.info("Redirect URIs: " + String.join(",", oAuthRegisterBody.getRedirect_uris()));
        log.info("Grant types: " + String.join(",", oAuthRegisterBody.getGrant_types()));
        log.info("Response types: " + String.join(",", oAuthRegisterBody.getResponse_types()));
        log.info("Token endpoint auth method: " + oAuthRegisterBody.getToken_endpoint_auth_method());

        // TODO: Make configurable
        String client_id = "1045897086839-7dhg0h1rbc9kdeklfdghtfj9r85p08dj.apps.googleusercontent.com";

        StringBuilder body = new StringBuilder("{");
        body.append("\"client_id\":\"" + client_id + "\"");
        body.append(",\"redirect_uris\":[\"" + oAuthRegisterBody.getRedirect_uris()[0] + "\"]");
        body.append(",\"token_endpoint\":\"" + defaultHostnameMailBody + "/token" + "\"");
        body.append("}");

        return new ResponseEntity<>(body.toString(), HttpStatus.OK);
    }

    /**
     * Check whether user is authenticated / authorized
     */
    @GetMapping(value = "/authorize")
    @Operation(summary="Check whether user is authenticated / authorized. If not authenticated, then redirect to single-sign-on server.")
    public ResponseEntity<?> authorize(
        @Parameter(name = "response_type", description = "Response type, e.g., code", required = false)
        @RequestParam(value = "response_type", required = false) String responseType,
        @Parameter(name = "redirect_uri", description = "Redirect URI, e.g., http://localhost:6274/oauth/callback", required = true)
        @RequestParam(value = "redirect_uri", required = true) String redirectUri,
        @Parameter(name = "state", description = "State, e.g., 4dfa51ab3da5ab6efcad70bb4a5037dc37512ad3705e1a6201d0727552dace0b", required = true)
        @RequestParam(value = "state", required = true) String state,
        @Parameter(name = "client_id", description = "Client Id, e.g., 1045897086839-7dhg0h1rbc9kdeklfdghtfj9r85p08dj.apps.googleusercontent.com or 71098c9b-6ec0-483d-8c68-c98c7bef085e. IMPORTANT: Make sure to configure iam.oauth.client.secret accordingly!", required = true)
        @RequestParam(value = "client_id", required = true) String clientId,
        @Parameter(name = "scope", description = "Scope, e.g., 'openid email profile'", required = false)
        @RequestParam(value = "scope", required = false) String scope,
        @Parameter(name = "code_challenge", description = "Code challenge", required = false)
        @RequestParam(value = "code_challenge", required = false) String codeChallenge,
        @Parameter(name = "code_challenge_method", description = "Code challenge method, e.g., S256", required = false)
        @RequestParam(value = "code_challenge_method", required = false) String codeChallengeMethod,
        HttpServletRequest request,
        HttpServletResponse response) {

        log.info("Try to authorize client ...");

        log.info("Response type: " + responseType);
        log.info("Redirect URI: " + redirectUri);

        log.info("State: " + state);
        log.info("Client ID: " + clientId);
        try {
            iamService.saveOAuthClientId(clientId, state);
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
        }

        log.info("Scope: " + scope);
        log.info("Code challenge: "  + codeChallenge);
        log.info("Code challenge method: " + codeChallengeMethod);

        boolean authenticated = authenticationService.userIsSignedInBySession(request);
        if (!authenticated) {
            log.info("User is not authenticated yet.");

            String oAuthUrl = iamOAuthAuthURL;

            oAuthUrl = oAuthUrl + "?client_id=" + clientId;
            String configuredScope = URLEncoder.encode(iamOAuthScope, StandardCharsets.UTF_8);
            log.info("Configured scope by Katie: " + configuredScope);
            oAuthUrl = oAuthUrl + "&scope=" + configuredScope;
            oAuthUrl = oAuthUrl + "&redirect_uri=" + redirectUri;
            oAuthUrl = oAuthUrl + "&response_type=" + responseType;
            oAuthUrl = oAuthUrl + "&state=" + URLEncoder.encode(state, StandardCharsets.UTF_8);

            if (oAuthUrl.contains("google")) {
                String nonce = "0394852-3190485-2490358";
                oAuthUrl = oAuthUrl + "&nonce=" + nonce;
            }

            redirectUri = oAuthUrl;
            log.info("Redirect to: " + redirectUri);
        } else {
            String username = authenticationService.getUsername();
            log.info("User '" + username + "' already authenticated successfully.");
            // TODO: Consider replacing the sleep by displaying a simple intermediate page (HTML) (e.g., "Would you like to grant YourApp access to Katie?") with an "Allow" button.
            // INFO: Sleep a little in order to prevent race condition
            try {
                for (int i = 0; i < 2; i++) {
                    log.info("Sleep for 2 seconds in order to avoid race condition ...");
                    Thread.sleep(2000);
                }
            } catch(Exception e) {
                log.error(e.getMessage(), e);
            }

            String code = KATIE_PREFIX + username; // TODO: Replace hack, send user to Katie oauth page, similar to https://accounts.google.com/o/oauth2/v2/auth resp. https://accounts.google.com/v3/signin/accountchooser
            redirectUri = redirectUri + "?code=" + code + "&state=" + URLEncoder.encode(state, StandardCharsets.UTF_8);
        }

        HttpHeaders headers = new HttpHeaders();
        headers.add("Location", redirectUri);
        return new ResponseEntity<>(headers, HttpStatus.TEMPORARY_REDIRECT);
    }

    /**
     * Get state and Microsoft's authorization URL
     */
    @GetMapping(value = "/api/v1/oauth/microsoft/authorize",
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary="Get state and Microsoft's authorization URL")
    public ResponseEntity<?> getStateAndMicrosoftsAuthorizationURL(
            HttpServletRequest request,
            HttpServletResponse response) throws Exception  {

        String state = iamService.generateState();
        iamService.saveOAuthClientId(msClientId, state);

        StringBuilder body = new StringBuilder("{");
        body.append("\"state\":\"" + state + "\"");
        body.append(",\"authorization-url\":\"" + iamOAuthAuthURL + "\"");
        body.append(",\"client-id\":\"" + msClientId + "\"");
        body.append(",\"scope\":\"" + iamOAuthScope + "\"");
        // TODO: Replace endpoint '/oauth/openid/callback' (see ServerConfigurationPublic.java)
        body.append(",\"redirect-uri\":\"" + defaultHostnameMailBody + "/oauth/openid/callback" + "\"");
        body.append("}");

        return new ResponseEntity<>(body.toString(), HttpStatus.OK);
    }

    /**
     * Get access token to access Katie MCP
     */
    @PostMapping(value = "/token",
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary="Get access token to access Katie MCP")
    public ResponseEntity<?> getToken(
            @Parameter(name = "grant_type", description = "Grant type, e.g. authorization_code", required = true)
            @RequestParam(value = "grant_type", required = true) String grantType,
            @Parameter(name = "redirect_urli", description = "Redirect URI", required = false)
            @RequestParam(value = "redirect_uri", required = false) String redirectUri,
            @Parameter(name = "code", description = "TODO", required = false)
            @RequestParam(value = "code", required = false) String code,
            @Parameter(name = "code_verifier", description = "TODO", required = false)
            @RequestParam(value = "code_verifier", required = false) String codeVerifier,
            @Parameter(name = "client_id", description = "Client Id, e.g., 1045897086839-7dhg0h1rbc9kdeklfdghtfj9r85p08dj.apps.googleusercontent.com or 71098c9b-6ec0-483d-8c68-c98c7bef085e", required = false)
            @RequestParam(value = "client_id", required = false) String clientId,
            HttpServletRequest request,
            HttpServletResponse response) throws Exception  {

        log.info("Try to get access token to access Katie MCP ...");

        String username = null;
        if (code.startsWith(KATIE_PREFIX)) {
            username = code.substring(KATIE_PREFIX.length()); // TODO: getToken() is a back-channel request and therefore we have to get username otherwise
        } else {
            log.info("Get scope information from issuer '" + iamOAuthTokenURL + "' using code '" + code + "' ...");

            // TODO: Get scope from request
            //String scope = "https://graph.microsoft.com/.default";
            String scope = URLEncoder.encode("openid email profile", StandardCharsets.UTF_8);

            username = getUsernameFromIssuer(scope, grantType, clientId, code, redirectUri);
        }

        log.info("Username: " + username);

        log.info("Generate access token for user '" + username + "' ...");
        User user = iamService.getUserByUsername(new Username(username), false, false);

        if (user == null) {
            log.warn("No such user '" + username + "'!");
            return new ResponseEntity<>(HttpStatus.BAD_REQUEST);
        }

        String[] domainIDs = domainService.getDomainIDsUserIsMemberOf(user);
        String domainId = domainIDs[0]; // TODO: Select domain Id ...
        HashMap<String, String> claims = new HashMap<String, String>();
        claims.put(JwtService.JWT_CLAIM_ENDPOINT, "/mcp");
        claims.put(JwtService.JWT_CLAIM_SCOPE, "search");
        long seconds = 3600;
        String token = jwtService.generateJWT(username, domainId, seconds, claims);

        StringBuilder body = new StringBuilder("{");
        body.append("\"token_type\":\"Bearer\"");
        body.append(",\"access_token\":\"" + token + "\"");
        body.append(",\"expires_in\":" + seconds);
        body.append(",\"" + JwtService.JWT_CLAIM_SCOPE + "\":\"mcp\"");
        body.append("}");

        return new ResponseEntity<>(body.toString(), HttpStatus.OK);
    }

    /**
     * OAuth callback
     */
    @GetMapping(value = "/oauth/openid/callback")
    @Operation(summary="OAuth callback")
    public ResponseEntity<?> oauthCallback(
            @Parameter(name = "state", description = "TODO", required = false)
            @RequestParam(value = "state", required = false) String state,
            @Parameter(name = "session_state", description = "TODO", required = false)
            @RequestParam(value = "session_state", required = false) String sessionState,
            @Parameter(name = "code", description = "TODO", required = true)
            @RequestParam(value = "code", required = true) String code,
            @Parameter(name = "iss", description = "Issuer, e.g., https://accounts.google.com", required = false)
            @RequestParam(value = "iss", required = false) String iss,
            @Parameter(name = "scope", description = "Scope", required = false)
            @RequestParam(value = "scope", required = false) String scope,
            @Parameter(name = "authuser", description = "TODO", required = false)
            @RequestParam(value = "authuser", required = false) String authUser,
            @Parameter(name = "hd", description = "TODO", required = false)
            @RequestParam(value = "hd", required = false) String hd,
            @Parameter(name = "prompt", description = "TODO", required = false)
            @RequestParam(value = "prompt", required = false) String prompt,
            HttpServletRequest request,
            HttpServletResponse response) throws Exception  {

        log.info("Handle OAuth callback ...");

        log.info("Received Code, in order to request access token: " + code);
        log.info("State: " + state);
        log.info("Session state: " + sessionState);
        log.info("Received Scope: " + scope);
        log.info("Issuer: " + iss);
        log.info("Auth user: " + authUser);
        log.info("hd: " + hd);
        log.info("Prompt:" + prompt);

        //String grantType = "client_credentials";
        String grantType = "authorization_code";

        String clientId = getClientId(state);
        if (clientId == null) {
            return new ResponseEntity<>(HttpStatus.BAD_REQUEST);
        }

        //String useScope = "https://graph.microsoft.com/.default";
        String useScope = "openid email profile";
        if (scope != null) {
            log.warn("Scope received by callback, but we use the following scope nevertheless: " + useScope);
        }
        // TODO: Replace endpoint '/oauth/openid/callback' (see ServerConfigurationPublic.java)
        String redirectUri = defaultHostnameMailBody + "/oauth/openid/callback";
        String username = getUsernameFromIssuer(useScope, grantType, clientId, code, redirectUri);
        log.info("Username: " + username);

        if (username == null) {
            log.error("No username could be retrieved from issuer '" + iamOAuthTokenURL + "'!");
            return new ResponseEntity<>(HttpStatus.UNAUTHORIZED);
        }

        User user = iamService.getUserByUsername(new Username(username), false, false);
        if (user == null) {
            log.error("No such user '" + username + "' registered within Katie!");
            return new ResponseEntity<>(HttpStatus.FORBIDDEN);
        }

        if (!authenticationService.userIsSignedInBySession(request)) {
            try {
                // INFO: Identity was verified by the issuer (ID token), therefore login without password (similar to JWT and remember-me login)
                authenticationService.login(request, user.getUsername(), null);
                log.info("User '" + username + "' was signed in successfully using OAuth.");
            } catch (Exception e) {
                log.error("Login of user '" + username + "' failed: " + e.getMessage(), e);
                return new ResponseEntity<>(HttpStatus.FORBIDDEN);
            }
        } else {
            log.info("User '" + authenticationService.getUsername() + "' has already a valid session.");
        }

        log.info("User '" + username + "' exists and is signed in, redirect to dashboard ...");
        HttpHeaders headers = new HttpHeaders();
        headers.add("Location", defaultHostnameMailBody + "/#/dashboard");
        return new ResponseEntity<>(headers, HttpStatus.FOUND);
    }

    /**
     * Get username from issuer
     * @param scope Scope, e.g., https://graph.microsoft.com/.default
     */
    private String getUsernameFromIssuer(String scope, String grantType, String clientId, String code, String redirectUri) {
        log.info("Get username from issuer ...");

        scope = URLEncoder.encode(scope, StandardCharsets.UTF_8);
        Map<String, String> tokens = microsoftAuthorizationService.getAccessAndIDToken(iamOAuthTokenURL, grantType, clientId, iamOAuthClientSecret, code, redirectUri, scope);

        String idToken = tokens.get(microsoftAuthorizationService.ID_TOKEN);
        if (idToken != null) {
            String username = jwtService.getPayloadClaimValue(idToken, "email");

            String shortname = jwtService.getPayloadClaimValue(idToken, "onPremisesSamAccountName");
            log.info("Shortname: " + shortname);

            JsonNode groupsNode = jwtService.getPayloadClaimNode(idToken, "groups");
            if (groupsNode != null && groupsNode.isArray()) {
                for (int i = 0; i < groupsNode.size(); i++) {
                    log.info("Group: " + groupsNode.get(i).asText());
                }
            }

            return username;
        } else {
            log.error("No ID token could be retrieved!");
            return null;
        }

        /*
        String accessToken = tokens.get(microsoftAuthorizationService.ACCESS_TOKEN);
        log.info("Access token: " + accessToken);

        if (accessToken != null) {
            String username = microsoftAuthorizationService.getUserEMail(iamOAuthUserinfoURL, accessToken);

            String shortname = microsoftAuthorizationService.getSAMAccountName(accessToken);
            log.info("Shortname: " + shortname);

            List<String> groups = microsoftAuthorizationService.getGroups(accessToken);
            for (String group : groups) {
                log.info("Group: " + group);
            }

            return username;
        } else {
            log.error("No access token could be retrieved!");
            return null;
        }
         */
    }

    /**
     * Get client id associated with state
     * @param state State, e.g., "4dfa51ab3da5ab6efcad70bb4a5037dc37512ad3705e1a6201d0727552dace0b"
     * @return client id, e.g., "1045897086839-7dhg0h1rbc9kdeklfdghtfj9r85p08dj.apps.googleusercontent.com" or "71098c9b-6ec0-483d-8c68-c98c7bef085e"
     */
    private String getClientId(String state) {
        try {
            return iamService.getOAuthClientId(state).getClientId();
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            return null;
        }
    }
}
