import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

public class Main {
    enum NodeType {
        FILE,
        FOLDER
    }

    static final class Node {
        final String name;
        final NodeType type;
        int size;
        final List<Node> children;
        final Map<String, Node> childIndex;

        Node(String name, NodeType type, int size) {
            this.name = name;
            this.type = type;
            this.size = size;
            this.children = new ArrayList<>();
            this.childIndex = new LinkedHashMap<>();
        }

        Node getChild(String name) {
            return childIndex.get(name);
        }

        void addChild(Node child) {
            if (childIndex.containsKey(child.name)) {
                throw new IllegalArgumentException("Already exists: " + child.name);
            }
            children.add(child);
            childIndex.put(child.name, child);
        }
    }

    static final class FileSystem {
        private final Node root;
        private static final Comparator<Node> TREE_ORDER =
                Comparator.<Node>comparingInt(n -> n.type == NodeType.FOLDER ? 0 : 1)
                        .thenComparing(n -> n.name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(n -> n.name);

        FileSystem() {
            this.root = new Node("/", NodeType.FOLDER, 0);
        }

        public void mkdir(String name) {
            String normalized = normalize(name);
            if (normalized.isEmpty()) throw new IllegalArgumentException("Empty path");
            mkdirPath(normalized);
        }

        public void touch(String name, int size) {
            if (size < 0) throw new IllegalArgumentException("size must be >= 0");
            String normalized = normalize(name);
            if (normalized.isEmpty()) throw new IllegalArgumentException("Empty path");
            TouchTarget target = splitParentAndLeaf(name);
            Node parent = mkdirPath(target.parentPath);
            Node existing = parent.getChild(target.leaf);
            if (existing == null) {
                parent.addChild(new Node(target.leaf, NodeType.FILE, size));
                return;
            }
            if (existing.type != NodeType.FILE) {
                throw new IllegalArgumentException("Path is a folder: " + normalized);
            }
            existing.size = size;
        }

        public String getTreeStructure() {
            StringBuilder sb = new StringBuilder();
            render(sb, root, 0);
            return sb.toString();
        }

        private void render(StringBuilder sb, Node node, int depth) {
            for (int i = 0; i < depth; i++) sb.append("  ");
            if (node == root) {
                sb.append("/").append('\n');
            } else if (node.type == NodeType.FOLDER) {
                sb.append(node.name).append("/").append(" (").append(folderSize(node)).append(")").append('\n');
            } else {
                sb.append(node.name).append(" (").append(node.size).append(")").append('\n');
            }
            if (node.type == NodeType.FOLDER) {
                List<Node> ordered = new ArrayList<>(node.children);
                ordered.sort(TREE_ORDER);
                for (Node child : ordered) {
                    render(sb, child, depth + 1);
                }
            }
        }

        private int folderSize(Node folder) {
            int total = 0;
            for (Node child : folder.children) {
                if (child.type == NodeType.FILE) {
                    total += child.size;
                } else {
                    total += folderSize(child);
                }
            }
            return total;
        }

        private Node mkdirPath(String rawPath) {
            String path = normalize(rawPath);
            if (path.isEmpty() || path.equals("/")) return root;

            String[] parts = path.split("/");
            Node cur = root;
            for (String part : parts) {
                if (part.isEmpty()) throw new IllegalArgumentException("Invalid path: " + rawPath);
                Node next = cur.getChild(part);
                if (next == null) {
                    next = new Node(part, NodeType.FOLDER, 0);
                    cur.addChild(next);
                } else if (next.type != NodeType.FOLDER) {
                    throw new IllegalArgumentException("Path is a file: " + part);
                }
                cur = next;
            }
            return cur;
        }

        private static String normalize(String rawPath) {
            if (rawPath == null) return "";
            String p = rawPath.trim().replace('\\', '/');
            while (p.contains("//")) p = p.replace("//", "/");
            while (p.startsWith("/")) p = p.substring(1);
            while (p.endsWith("/") && p.length() > 0) p = p.substring(0, p.length() - 1);
            return p;
        }

        private static final class TouchTarget {
            final String parentPath;
            final String leaf;

            TouchTarget(String parentPath, String leaf) {
                this.parentPath = parentPath;
                this.leaf = leaf;
            }
        }

        private static TouchTarget splitParentAndLeaf(String rawPath) {
            String path = normalize(rawPath);
            if (path.isEmpty()) throw new IllegalArgumentException("Empty path");
            int idx = path.lastIndexOf('/');
            if (idx < 0) return new TouchTarget("/", path);
            String parent = path.substring(0, idx);
            String leaf = path.substring(idx + 1);
            if (leaf.isEmpty()) throw new IllegalArgumentException("Invalid path: " + rawPath);
            return new TouchTarget(parent, leaf);
        }
    }

    public static void main(String[] args) {
        FileSystem fs = new FileSystem();
        Scanner sc = new Scanner(System.in);

        while (sc.hasNextLine()) {
            String line = sc.nextLine();
            if (line == null) break;
            line = line.trim();
            if (line.isEmpty()) continue;

            String[] tokens = line.split("\\s+");
            String cmd = tokens[0].toLowerCase();

            try {
                switch (cmd) {
                    case "mkdir": {
                        if (tokens.length != 2) throw new IllegalArgumentException("Usage: mkdir <path>");
                        fs.mkdir(tokens[1]);
                        System.out.println("OK");
                        break;
                    }
                    case "touch": {
                        if (tokens.length != 3) throw new IllegalArgumentException("Usage: touch <path> <size>");
                        int size = Integer.parseInt(tokens[2]);
                        fs.touch(tokens[1], size);
                        System.out.println("OK");
                        break;
                    }
                    case "tree": {
                        System.out.print(fs.getTreeStructure());
                        break;
                    }
                    case "exit":
                    case "quit": {
                        return;
                    }
                    default:
                        System.out.println("ERR Unknown command: " + tokens[0]);
                }
            } catch (Exception e) {
                String msg = e.getMessage();
                if (msg == null || msg.isBlank()) msg = e.getClass().getSimpleName();
                System.out.println("ERR " + msg);
            }
            System.out.flush();
        }
    }
}

