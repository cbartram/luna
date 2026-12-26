# Login keys

The client encrypts the username and password of every login with an RSA key. The server needs the private half of that
key to read them, and the client needs the public half. No key is in the repository or in the Docker image, because a
key that everyone can download protects nobody. The server does not start until you have made a pair.

| File | Goes to | Secret |
| --- | --- | --- |
| `rsapriv.json` | The server, in this folder | Yes. Anyone who has it can read the passwords of your players |
| `rsapub.json` | The client, as two lines in its `client.properties` | No |

Git and the Docker build both ignore `*.json` in this folder, so a key you put here stays on your machine.

## 1. Generate a pair

From the root of the repository:

```bash
./gradlew rsakeygen -PrsaOutputDir=data/net/rsa
```

This writes both files into this folder. It needs Java 11 or newer and does not compile the server. The task never
replaces a key: it stops when either file is already there. Without `-PrsaOutputDir` the files go to `build/rsakeygen`.

## 2. Give the server the private half

* **From source:** nothing to do. The server reads `data/net/rsa/rsapriv.json` when it starts.
* **Docker Compose:** `compose.yaml` mounts `data/net/rsa/rsapriv.json` into the container. Only on Linux with a uid
  other than 1000 there is one more step, see [Login keys](../../../docker/README.md#login-keys) in the Docker guide.
* **Docker without Compose:** mount the file at `/etc/luna/net/rsa/rsapriv.json`, see
  [Building the image yourself](../../../docker/README.md#building-the-image-yourself) for the command.
* **Kubernetes:** store the file in a Secret and mount that at `/etc/luna/net/rsa`:

  ```bash
  kubectl -n luna create secret generic luna-rsa --from-file=rsapriv.json=data/net/rsa/rsapriv.json
  ```

## 3. Give the client the public half

Open `rsapub.json` and copy its two values into `client.properties` in
[luna-client](https://github.com/cbartram/luna-client):

```properties
rsaEnabled=true
rsaModulus=<modulus from rsapub.json>
rsaExponent=<exponent from rsapub.json>
```

A client jar holds the settings it was built with, so build a new one with `./gradlew jar` and send it to your players.

## Replacing a key

Delete or move both files, then follow the three steps again and restart the server. Clients with the old public half
cannot log in any more, so hand out the new client at the same time. Saves, bank PINs and passwords do not depend on
this key.

If a private key was ever committed, published in an image or sent to someone, replace it. Deleting the file does not
help, because the old copy stays in the Git history or the image.

## What the key protects

It covers the username, the password and the seeds of the cipher that hides packet numbers. Everything after the login,
such as chat, is not encrypted. The key is 1024 bits, the size that fits the login packet of revision 377. For a server
on the internet, treat it as the minimum and put an encrypted connection such as a VPN around it where you can.
