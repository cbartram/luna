# Saved logins

With "Stay logged in" ticked, luna-client asks for the password once. After that its title screen shows
**Play now as &lt;username&gt;**, and one click logs in.

## How it works

1. The player logs in with the password. The client makes up a secret of 32 random bytes and puts it behind the password
   in the login block, which only the server's RSA key can decrypt.
2. If the password is right, the server stores the SHA-256 of the secret in `data/net/saved_logins.json` and says so in
   its answer. Only then does the client write the secret to `~/luna/credentials.properties`.
3. "Play now" sends the username and the secret, without a password.

The client makes up the secret because nothing that the server sends is encrypted. A secret from the server could be read
on the way. The server also gives every connection its own challenge, so a recorded login cannot be sent again.

## When a saved login ends

* It was not used for `game.saved_login_days`, 90 by default. Every login starts the count again. With 0 the server saves
  no logins and always asks for the password. With `game.password_strength` set to `NONE` it saves none either, because
  it never checked the password.
* The account's password changed. Each saved login belongs to the password hash it was made with.
* The player typed `::forgetlogins` in game, which ends all of them on every computer.
* The account saved its login on an eleventh computer. The one that was not used for longest ends.

The client then removes its copy and asks for the password. "Log out" on the title screen only removes the copy of that
computer. A banned account stays out, and a saved login never creates an account.

## What it protects against

* Neither file holds a password. `saved_logins.json` holds hashes only, so a copy of it logs nobody in.
* `credentials.properties` is as good as the password for logging in, so only its owner's user account can read it. A
  program that runs as that user can too, as with RuneLite's file of the same name. After a theft, change the password or
  type `::forgetlogins`. The Bank PIN still guards the bank and the password.
* The file has one login for each server address, so a server on the same computer never gets the secret of another.

## The login block

Behind the password in the RSA block follow one byte and the 32 bytes of the secret. The byte is 1 to save the login and
2 to log in with it, in which case the password is empty. Servers and clients that do not know about this skip it. In the
answer, the third byte has 2 added to it when the secret works from now on. The 1 in it still marks a suspected bot.

The code is in `SavedLogins`, `TokenStore` and `LoginSecret` here, and in `luna.SavedLogins` in luna-client.
