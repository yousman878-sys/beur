import java.io.*;
import java.net.*;
import java.util.*;

public class ChatServer {
    private static final int PORT = 1234;
    private static final Map<String, ClientHandler> clients = Collections.synchronizedMap(new HashMap<>());
    private static final Map<String, Set<String>> groups = Collections.synchronizedMap(new HashMap<>());

    public static void main(String[] args) throws IOException {
        ServerSocket serverSocket = new ServerSocket(PORT);
        System.out.println("✅ Serveur démarré sur le port " + PORT);

        while (true) {
            Socket socket = serverSocket.accept();
            new ClientHandler(socket).start();
        }
    }

    static class ClientHandler extends Thread {
        private final Socket socket;
        private String username;
        private BufferedReader in;
        private PrintWriter out;

        public ClientHandler(Socket socket) {
            this.socket = socket;
        }

        public void run() {
            try {
                in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                out = new PrintWriter(socket.getOutputStream(), true);

                out.println("Entrez votre nom:");
                username = in.readLine();

                if (username == null || username.isEmpty() || clients.containsKey(username)) {
                    out.println("REFUSED");
                    socket.close();
                    return;
                }

                clients.put(username, this);
                sendClientList();
                sendGroupList();

                String msg;
                while ((msg = in.readLine()) != null) {
                    if (msg.startsWith("GROUP:")) {
                        // Création groupe
                        String[] parts = msg.substring(6).split(":", 2);
                        String groupName = parts[0];
                        Set<String> members = new HashSet<>(Arrays.asList(parts[1].split(",")));
                        groups.put(groupName, members);
                        notifyGroupMembers(groupName, members);
                    } else if (msg.startsWith("@")) {
                        // MP
                        String[] parts = msg.split(":", 2);
                        String target = parts[0].substring(1);
                        String content = parts.length > 1 ? parts[1] : "";
                        sendTo(target, username + ": " + content);
                    } else if (msg.startsWith("#ALL:")) {
                        // Broadcast
                        String content = msg.substring(5);
                        for (String user : clients.keySet()) {
                            if (!user.equals(username)) {
                                sendTo(user, "[Broadcast] " + username + ": " + content);
                            }
                        }
                    } else if (msg.startsWith("#")) {
                        // Multicast
                        String[] parts = msg.split(":", 2);
                        String[] targets = parts[0].substring(1).split(",");
                        String content = parts.length > 1 ? parts[1] : "";
                        for (String t : targets) {
                            t = t.trim();
                            if (!t.equals(username)) sendTo(t, "[Multicast] " + username + ": " + content);
                        }
                    } else if (msg.startsWith("GRPMSG:")) {
                        // Message groupe
                        String[] parts = msg.substring(7).split(":", 2);
                        String groupName = parts[0];
                        String content = parts.length > 1 ? parts[1] : "";
                        Set<String> members = groups.get(groupName);
                        if (members != null) {
                            for (String m : members) {
                                if (!m.equals(username)) sendTo(m, "[" + groupName + "] " + username + ": " + content);
                            }
                        }
                    }
                }
            } catch (IOException e) {
                System.out.println("❌ Erreur avec " + username);
            } finally {
                clients.remove(username);
                sendClientList();
                try { socket.close(); } catch (IOException ignored) {}
            }
        }

        private void sendTo(String user, String message) {
            ClientHandler client = clients.get(user);
            if (client != null) client.out.println(message);
        }

        private void sendClientList() {
            String list = "LIST:" + String.join(",", clients.keySet());
            for (ClientHandler c : clients.values()) c.out.println(list);
        }

        private void sendGroupList() {
            for (Map.Entry<String, Set<String>> entry : groups.entrySet()) {
                notifyGroupMembers(entry.getKey(), entry.getValue());
            }
        }

        private void notifyGroupMembers(String groupName, Set<String> members) {
            String groupLine = "GROUPSYNC:" + groupName;
            for (String member : members) {
                ClientHandler client = clients.get(member);
                if (client != null) client.out.println(groupLine);
            }
        }
    }
}
