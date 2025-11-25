import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.List;



public class ChatClient {

    private BufferedReader in;
    private PrintWriter out;

    private JFrame frame = new JFrame("💬 Room Chat");
    private JTextArea chatArea = new JTextArea();
    private JTextField topField = new JTextField();      // Barre combinée (recherche / multicast / broadcast)
    private JTextField bottomField = new JTextField();   // Barre d’envoi pour MP
    private DefaultListModel<String> discussionModel = new DefaultListModel<>();
    private JList<String> discussionList = new JList<>(discussionModel);
    private Map<String, List<String>> history = new HashMap<>();
    private String username = "";
    private String currentTarget = "";

    public ChatClient(String serverAddress) throws IOException {
        Socket socket = new Socket(serverAddress, 1234);
        in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
        out = new PrintWriter(socket.getOutputStream(), true);

        // --- Interface ---
        chatArea.setEditable(false);
        chatArea.setFont(new Font("SansSerif", Font.PLAIN, 14));
        topField.setFont(new Font("SansSerif", Font.PLAIN, 14));
        bottomField.setFont(new Font("SansSerif", Font.PLAIN, 14));
        discussionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        // --- Choix discussion ---
        discussionList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                currentTarget = discussionList.getSelectedValue();
                showHistory(currentTarget);
            }
        });

        // --- Top Buttons ---
        JButton searchBtn = new JButton("Rechercher");
        JButton sendTopBtn = new JButton("Envoyer");
        JButton groupBtn = new JButton("Créer un groupe");
        JButton helpBtn = new JButton("Aide");

        searchBtn.addActionListener(e -> performSearch());
        sendTopBtn.addActionListener(e -> performMulticastOrBroadcast());
        groupBtn.addActionListener(e -> createGroup());
        helpBtn.addActionListener(e -> showHelp());

        username = JOptionPane.showInputDialog(frame, "Entrez votre nom:");
        out.println(username);

        JLabel profileLabel = new JLabel("👤 " + username);
        profileLabel.setFont(new Font("SansSerif", Font.BOLD, 14));

        // --- Top Panel (nom + icône + boutons) ---
        JPanel topPanel = new JPanel(new BorderLayout());
        JPanel topLeft = new JPanel(new FlowLayout(FlowLayout.LEFT));
        topLeft.add(profileLabel);
        JPanel topRight = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        topRight.add(groupBtn);
        topRight.add(helpBtn);
        topPanel.add(topLeft, BorderLayout.WEST);
        topPanel.add(topRight, BorderLayout.EAST);

        // --- Barre combinée (sa propre ligne) ---
        JPanel topSearchPanel = new JPanel(new BorderLayout());
        topField.setPreferredSize(new Dimension(700, 30));
        JPanel topButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        topButtons.add(searchBtn);
        topButtons.add(sendTopBtn);
        topSearchPanel.add(topField, BorderLayout.CENTER);
        topSearchPanel.add(topButtons, BorderLayout.EAST);

        // --- Conteneur top vertical ---
        JPanel topContainer = new JPanel();
        topContainer.setLayout(new BoxLayout(topContainer, BoxLayout.Y_AXIS));
        topContainer.add(topPanel);
        topContainer.add(topSearchPanel);
        frame.add(topContainer, BorderLayout.NORTH);

        // --- Liste discussions à gauche ---
        JScrollPane discussionScroll = new JScrollPane(discussionList);
        discussionScroll.setPreferredSize(new Dimension(220, 0));
        frame.add(discussionScroll, BorderLayout.WEST);

        // --- Chat central + barre d’envoi ---
        JPanel centerPanel = new JPanel(new BorderLayout());
        JScrollPane chatScroll = new JScrollPane(chatArea);
        centerPanel.add(chatScroll, BorderLayout.CENTER);

        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomField.setPreferredSize(new Dimension(0, 35));
        JButton sendBottomBtn = new JButton("Envoyer");
        sendBottomBtn.addActionListener(e -> sendMessage());
        bottomPanel.add(bottomField, BorderLayout.CENTER);
        bottomPanel.add(sendBottomBtn, BorderLayout.EAST);

        centerPanel.add(bottomPanel, BorderLayout.SOUTH);
        frame.add(centerPanel, BorderLayout.CENTER);

        // --- Frame ---
        frame.setSize(900, 550);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setVisible(true);

        // --- Thread réception messages ---
        new Thread(() -> {
            try {
                String line;
                while ((line = in.readLine()) != null) {
                    if (line.equals("REFUSED")) {
                        JOptionPane.showMessageDialog(frame, "Nom déjà utilisé. Veuillez réessayer.");
                        System.exit(0);
                    } else if (line.startsWith("LIST:")) {
                        updateDiscussions(line.substring(5));
                    } else if (line.startsWith("GROUPSYNC:")) {
                        String groupName = line.substring(10);
                        String key = "Groupe:" + groupName;
                        if (!discussionModel.contains(key)) {
                            discussionModel.addElement(key);
                            history.put(key, new ArrayList<>());
                        }
                    } else {
                        String source = detectSource(line);
                        addToHistory(source, line);
                        if (source.equals(currentTarget)) {
                            chatArea.append(formatMessage(line) + "\n");
                        } else {
                            highlightDiscussion(source);
                        }
                    }
                }
            } catch (IOException e) {
                chatArea.append("❌ Connexion perdue.\n");
            }
        }).start();
    }

    // --- Envoi MP ---
    private void sendMessage() {
        String msg = bottomField.getText().trim();
        if (!msg.isEmpty() && currentTarget != null && !currentTarget.isEmpty()) {
            if (currentTarget.startsWith("Groupe:")) {
                out.println("GRPMSG:" + currentTarget.substring(7) + ":" + msg);
                addToHistory(currentTarget, "Moi: " + msg);
            } else {
                out.println("@" + currentTarget + ":" + msg);
                addToHistory(currentTarget, "Moi: " + msg);
            }
            bottomField.setText("");
            showHistory(currentTarget);
        }
    }

    // --- Multicast / Broadcast ---
    private void performMulticastOrBroadcast() {
        String input = topField.getText().trim();
        if (input.startsWith("#ALL:")) {
            String msg = input.substring(5).trim();
            int confirm = JOptionPane.showConfirmDialog(frame,
                    "Envoyer ce message à tous les connectés ?", "Broadcast",
                    JOptionPane.YES_NO_OPTION);
            if (confirm == JOptionPane.YES_OPTION) {
                out.println("#ALL:" + msg);
                String key = "Broadcast";
                if (!discussionModel.contains(key)) discussionModel.addElement(key);
                addToHistory(key, "Moi → tous: " + msg);
                currentTarget = key;
                showHistory(key);
            }
        } else if (input.contains(":")) {
            String[] parts = input.split(":", 2);
            String names = parts[0].trim();
            String msg = parts[1].trim();
            List<String> invalid = new ArrayList<>();
            for (String name : names.split(",")) {
                name = name.trim();
                if (discussionModel.indexOf(name) == -1) invalid.add(name);
            }
            if (!invalid.isEmpty()) {
                JOptionPane.showMessageDialog(frame, "Erreur : destinataires non connectés → " +
                        String.join(", ", invalid));
            } else {
                int confirm = JOptionPane.showConfirmDialog(frame,
                        "Envoyer à " + names + " ?", "Multicast",
                        JOptionPane.YES_NO_OPTION);
                if (confirm == JOptionPane.YES_OPTION) {
                    out.println("#" + names + ":" + msg);
                    String key = "Multicast:" + names;
                    if (!discussionModel.contains(key)) discussionModel.addElement(key);
                    addToHistory(key, "Moi → " + names + ": " + msg);
                    currentTarget = key;
                    showHistory(key);
                }
            }
        }
        topField.setText("");
    }

    // --- Recherche ---
    private void performSearch() {
        String input = topField.getText().trim();
        if (input.contains(",")) {
            List<Integer> indices = new ArrayList<>();
            for (String name : input.split(",")) {
                name = name.trim();
                int idx = discussionModel.indexOf(name);
                if (idx != -1) indices.add(idx);
            }
            discussionList.clearSelection();
            for (int i : indices) discussionList.addSelectionInterval(i, i);
        }
    }

    // --- Création groupe ---
    private void createGroup() {
        List<String> contacts = new ArrayList<>();
        for (int i = 0; i < discussionModel.getSize(); i++) contacts.add(discussionModel.getElementAt(i));

        JCheckBox[] boxes = contacts.stream()
                .filter(c -> !c.startsWith("Groupe:") && !c.equals("Broadcast"))
                .map(JCheckBox::new).toArray(JCheckBox[]::new);

        JTextField groupNameField = new JTextField();
        JPanel panel = new JPanel(new GridLayout(boxes.length + 2, 1));
        panel.add(new JLabel("Nom du groupe:"));
        panel.add(groupNameField);
        for (JCheckBox box : boxes) panel.add(box);

        int result = JOptionPane.showConfirmDialog(frame, panel, "Créer un groupe", JOptionPane.OK_CANCEL_OPTION);
        if (result == JOptionPane.OK_OPTION) {
            String groupName = groupNameField.getText().trim();
            List<String> members = new ArrayList<>();
            for (JCheckBox box : boxes) if (box.isSelected()) members.add(box.getText());
            if (!groupName.isEmpty() && !members.isEmpty()) {
                out.println("GROUP:" + groupName + ":" + String.join(",", members));
                String key = "Groupe:" + groupName;
                if (!discussionModel.contains(key)) discussionModel.addElement(key);
                history.put(key, new ArrayList<>());
                currentTarget = key;
                showHistory(key);
            }
        }
    }

    private void showHelp() {
        JOptionPane.showMessageDialog(frame,
                "📘 Aide Room Chat\n\n" +
                        "• Cliquez sur un nom pour discuter en privé\n" +
                        "• Cliquez sur 'Créer un groupe' pour créer un salon multiclients\n" +
                        "• Utilisez la barre en haut pour multicast / broadcast :\n" +
                        "  - #nom1,nom2: message → crée discussion Multicast\n" +
                        "  - #ALL: message → crée discussion Broadcast\n" +
                        "• Surbrillance pour messages non lus\n",
                "Aide", JOptionPane.INFORMATION_MESSAGE);
    }

    private void updateDiscussions(String list) {
        SwingUtilities.invokeLater(() -> {
            for (String name : list.split(",")) {
                if (!name.equals(username) && !discussionModel.contains(name)) {
                    discussionModel.addElement(name);
                    history.put(name, new ArrayList<>());
                }
            }
        });
    }

    private void addToHistory(String target, String msg) {
        history.computeIfAbsent(target, k -> new ArrayList<>()).add(msg);
    }

    private void showHistory(String target) {
        chatArea.setText("");
        for (String m : history.getOrDefault(target, new ArrayList<>()))
            chatArea.append(formatMessage(m) + "\n");
    }

    private void highlightDiscussion(String target) {
        discussionList.setCellRenderer(new DefaultListCellRenderer() {
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value.equals(target) && !isSelected) {
                    label.setFont(label.getFont().deriveFont(Font.BOLD));
                    label.setBackground(new Color(220, 240, 255));
                }
                return label;
            }
        });
    }

    private String formatMessage(String msg) {
        if (msg.startsWith("Moi")) return "→ " + msg;
        return "← " + msg;
    }

    private String detectSource(String msg) {
        if (msg.startsWith("[")) {
            int end = msg.indexOf("]");
            if (end > 1) return "Groupe:" + msg.substring(1, end);
        } else if (msg.startsWith("[Broadcast]")) return "Broadcast";
        else if (msg.startsWith("[Multicast]")) return currentTarget.startsWith("Multicast:") ? currentTarget : "Multicast";
        else if (msg.contains(":")) return msg.split(":")[0];
        return "Inconnu";
    }

    public static void main(String[] args) throws Exception {
        new ChatClient("127.0.0.1");
    }
}
