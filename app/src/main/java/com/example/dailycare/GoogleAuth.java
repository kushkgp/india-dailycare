package com.example.dailycare;

import android.accounts.Account;
import android.content.Context;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.ClearTokenRequest;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Tasks;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;

/**
 * Google sign-in. The only permission asked for is drive.file: files this app creates,
 * and files or folders the user picks.
 */
final class GoogleAuth {
    private GoogleAuth() {}

    private static final List<Scope> SCOPES =
            Collections.singletonList(new Scope("https://www.googleapis.com/auth/drive.file"));

    /** The user has to sign in or agree again. */
    static final class SignInNeeded extends IOException {
        SignInNeeded() {
            super("Sign-in needed");
        }
    }

    /** Asks the user to choose an account and a Drive folder. */
    static AuthorizationRequest pickFolder() {
        return AuthorizationRequest.builder()
                .setRequestedScopes(SCOPES)
                .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_OAUTH_TRIGGER, "true")
                .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_ALLOW_FOLDER_SELECTION, "true")
                .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_MIMETYPES,
                        DriveSheets.FOLDER_TYPE)
                .setOptOutIncludingGrantedScopes(true)
                .setPrompt(AuthorizationRequest.Prompt.CONSENT | AuthorizationRequest.Prompt.SELECT_ACCOUNT)
                .build();
    }

    /** Lets the viewer select a spreadsheet already shared with their Google account. */
    static AuthorizationRequest pickFamilySheet(String fileId) {
        AuthorizationRequest.Builder request = AuthorizationRequest.builder().setRequestedScopes(SCOPES)
                .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_OAUTH_TRIGGER, "true")
                .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_MIMETYPES,
                        "application/vnd.google-apps.spreadsheet")
                .setOptOutIncludingGrantedScopes(true)
                .setPrompt(AuthorizationRequest.Prompt.CONSENT | AuthorizationRequest.Prompt.SELECT_ACCOUNT);
        if (fileId != null) request.addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_FILE_IDS, fileId);
        return request.build();
    }

    /** A token for the account already connected, without showing anything. Not for the main thread. */
    static String token(Context c, String email) throws IOException {
        AuthorizationRequest.Builder request = AuthorizationRequest.builder().setRequestedScopes(SCOPES);
        if (email != null && !email.isEmpty()) request.setAccount(new Account(email, "com.google"));
        try {
            AuthorizationResult result =
                    Tasks.await(Identity.getAuthorizationClient(c).authorize(request.build()));
            if (result.hasResolution() || result.getAccessToken() == null) throw new SignInNeeded();
            return result.getAccessToken();
        } catch (ExecutionException e) {
            throw new IOException("Google sign-in failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }

    /** Drops a token Google has rejected, so the next one is fresh. */
    static void forget(Context c, String token) {
        try {
            Tasks.await(Identity.getAuthorizationClient(c)
                    .clearToken(ClearTokenRequest.builder().setToken(token).build()));
        } catch (ExecutionException e) {
            // The next request will report the problem.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
