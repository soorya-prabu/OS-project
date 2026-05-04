import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;

public class CPUSchedulingSimulator extends JFrame {

    // ─── Color Palette ───────────────────────────────────────────────────────
    static final Color BG        = new Color(0x0D1117);
    static final Color SURFACE   = new Color(0x161B22);
    static final Color BORDER    = new Color(0x30363D);
    static final Color ACCENT    = new Color(0x58A6FF);
    static final Color GREEN     = new Color(0x3FB950);
    static final Color ORANGE    = new Color(0xF78166);
    static final Color PURPLE    = new Color(0xBC8CFF);
    static final Color YELLOW    = new Color(0xE3B341);
    static final Color TEXT      = new Color(0xE6EDF3);
    static final Color MUTED     = new Color(0x8B949E);
    static final Color RED       = new Color(0xF85149);

    static final Color[] PROC_COLORS = {
        new Color(0x58A6FF), new Color(0x3FB950), new Color(0xF78166),
        new Color(0xBC8CFF), new Color(0xE3B341), new Color(0x39D353),
        new Color(0xFF7B72), new Color(0xFFA657)
    };

    // ─── Data ────────────────────────────────────────────────────────────────
    static class Process {
        String id; int arrival, burst, priority, remaining;
        Color color;
        Process(String id, int arrival, int burst, int priority, Color color) {
            this.id = id; this.arrival = arrival;
            this.burst = burst; this.priority = priority;
            this.remaining = burst; this.color = color;
        }
        Process copy() {
            return new Process(id, arrival, burst, priority, color);
        }
    }

    static class GanttBlock {
        String pid; int start, end; Color color;
        GanttBlock(String pid, int start, int end, Color color) {
            this.pid = pid; this.start = start; this.end = end; this.color = color;
        }
    }

    static class Result {
        String pid; int arrival, burst, completion, waiting, turnaround;
        Result(String pid, int arrival, int burst, int completion) {
            this.pid = pid; this.arrival = arrival; this.burst = burst;
            this.completion = completion;
            this.turnaround = completion - arrival;
            this.waiting    = turnaround - burst;
        }
    }

    // ─── State ───────────────────────────────────────────────────────────────
    List<Process> processes = new ArrayList<>();
    List<GanttBlock> ganttBlocks = new ArrayList<>();
    List<Result>     results     = new ArrayList<>();
    int colorIndex = 0;

    // ─── UI components ───────────────────────────────────────────────────────
    JTable processTable;
    DefaultTableModel tableModel;
    GanttPanel ganttPanel;
    JTable resultTable;
    DefaultTableModel resultModel;
    JLabel avgWaitLabel, avgTurnLabel;
    JComboBox<String> algoBox;
    JSpinner quantumSpinner;
    JLabel quantumLabel;
    JPanel quantumPanel;

    // ─────────────────────────────────────────────────────────────────────────
    public CPUSchedulingSimulator() {
        setTitle("CPU Scheduling Simulator");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1200, 820);
        setMinimumSize(new Dimension(900, 650));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);
        setLayout(new BorderLayout(0, 0));

        add(buildHeader(),  BorderLayout.NORTH);
        add(buildCenter(),  BorderLayout.CENTER);
        add(buildFooter(),  BorderLayout.SOUTH);

        addDefaultProcesses();
        setVisible(true);
    }

    // ─── Header ──────────────────────────────────────────────────────────────
    JPanel buildHeader() {
        JPanel h = new JPanel(new BorderLayout());
        h.setBackground(SURFACE);
        h.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));
        h.setPreferredSize(new Dimension(0, 60));

        JLabel title = new JLabel("  ⚙  CPU Scheduling Simulator");
        title.setFont(new Font("Monospaced", Font.BOLD, 20));
        title.setForeground(ACCENT);
        h.add(title, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 12));
        right.setOpaque(false);

        JLabel algoLabel = label("Algorithm:", ACCENT, 13);
        algoBox = new JComboBox<>(new String[]{"FCFS", "SJF (Non-Preemptive)", "SJF (Preemptive)", "Round Robin", "Priority (Non-Preemptive)", "Priority (Preemptive)"});
        styleCombo(algoBox);
        algoBox.addActionListener(e -> toggleQuantum());

        quantumLabel = label("Quantum:", MUTED, 13);
        quantumSpinner = new JSpinner(new SpinnerNumberModel(2, 1, 100, 1));
        styleSpinner(quantumSpinner);
        quantumPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        quantumPanel.setOpaque(false);
        quantumPanel.add(quantumLabel);
        quantumPanel.add(quantumSpinner);

        JButton runBtn = button("▶  Run", ACCENT, BG);
        runBtn.addActionListener(e -> runSimulation());

        right.add(algoLabel); right.add(algoBox);
        right.add(quantumPanel);
        right.add(runBtn);
        h.add(right, BorderLayout.EAST);
        toggleQuantum();
        return h;
    }

    void toggleQuantum() {
        boolean rr = algoBox.getSelectedIndex() == 2;
        quantumPanel.setVisible(rr);
    }

    // ─── Center ──────────────────────────────────────────────────────────────
    JPanel buildCenter() {
        JPanel center = new JPanel(new BorderLayout(0, 0));
        center.setBackground(BG);

        // Left: process input
        JPanel left = buildProcessPanel();
        left.setPreferredSize(new Dimension(380, 0));

        // Right: results
        JPanel right = buildResultPanel();

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setDividerLocation(380);
        split.setDividerSize(4);
        split.setBorder(null);
        split.setBackground(BG);

        center.add(split, BorderLayout.CENTER);
        return center;
    }

    // ─── Process Input Panel ─────────────────────────────────────────────────
    JPanel buildProcessPanel() {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setBackground(SURFACE);
        p.setBorder(new CompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 0, 1, BORDER),
            new EmptyBorder(16, 16, 16, 16)
        ));

        JLabel title = label("Processes", TEXT, 15);
        title.setFont(new Font("Monospaced", Font.BOLD, 15));
        p.add(title, BorderLayout.NORTH);

        // Table
        String[] cols = {"PID", "Arrival", "Burst", "Priority"};
        tableModel = new DefaultTableModel(cols, 0) {
            public boolean isCellEditable(int r, int c) { return true; }
        };
        processTable = styledTable(tableModel);
        JScrollPane scroll = darkScroll(processTable);
        p.add(scroll, BorderLayout.CENTER);

        // Buttons
        JPanel btns = new JPanel(new GridLayout(1, 3, 8, 0));
        btns.setOpaque(false);
        btns.setBorder(new EmptyBorder(8, 0, 0, 0));

        JButton addBtn = button("+ Add Process", GREEN, BG);
        addBtn.addActionListener(e -> addProcess());

        JButton remBtn = button("− Remove", ORANGE, BG);
        remBtn.addActionListener(e -> removeProcess());

        JButton clearBtn = button("🗑 Clear All", RED, BG);
        clearBtn.addActionListener(e -> clearAllProcesses());

        btns.add(addBtn); btns.add(remBtn); btns.add(clearBtn);
        p.add(btns, BorderLayout.SOUTH);
        return p;
    }

    // ─── Result Panel ────────────────────────────────────────────────────────
    JPanel buildResultPanel() {
        JPanel p = new JPanel(new BorderLayout(0, 0));
        p.setBackground(BG);

        // Gantt chart area
        ganttPanel = new GanttPanel();
        ganttPanel.setPreferredSize(new Dimension(0, 150));
        ganttPanel.setBorder(new EmptyBorder(12, 16, 12, 16));

        JPanel ganttWrap = card("Gantt Chart");
        ganttWrap.setLayout(new BorderLayout());
        ganttWrap.add(ganttPanel, BorderLayout.CENTER);
        ganttWrap.setPreferredSize(new Dimension(0, 180));

        // Result table
        String[] rcols = {"PID", "Arrival", "Burst", "Completion", "Turnaround", "Waiting"};
        resultModel = new DefaultTableModel(rcols, 0) {
            public boolean isCellEditable(int r, int c) { return false; }
        };
        resultTable = styledTable(resultModel);
        JScrollPane rScroll = darkScroll(resultTable);

        JPanel tableCard = card("Results");
        tableCard.setLayout(new BorderLayout());
        tableCard.add(rScroll, BorderLayout.CENTER);

        // Averages and Export button
        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.setOpaque(false);
        
        JPanel avgRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 20, 8));
        avgRow.setOpaque(false);
        avgWaitLabel = label("Avg Waiting: —", MUTED, 13);
        avgTurnLabel = label("Avg Turnaround: —", MUTED, 13);
        avgRow.add(avgWaitLabel); 
        avgRow.add(avgTurnLabel);
        
        JButton exportBtn = button("📊 Export to CSV", ACCENT, BG);
        exportBtn.addActionListener(e -> exportToCSV());
        
        bottomPanel.add(avgRow, BorderLayout.WEST);
        bottomPanel.add(exportBtn, BorderLayout.EAST);
        tableCard.add(bottomPanel, BorderLayout.SOUTH);

        p.add(ganttWrap, BorderLayout.NORTH);
        p.add(tableCard, BorderLayout.CENTER);
        return p;
    }

    // ─── Footer ──────────────────────────────────────────────────────────────
    JPanel buildFooter() {
        JPanel f = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 6));
        f.setBackground(SURFACE);
        f.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER));
        f.add(label("FCFS  ·  SJF  ·  Round Robin  ·  Priority Scheduling  —  CPU Scheduling Simulator", MUTED, 11));
        return f;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ALGORITHMS
    // ─────────────────────────────────────────────────────────────────────────

    /** 1. FCFS — First Come First Served */
    void fcfs(List<Process> procs) {
        procs.sort(Comparator.comparingInt(x -> x.arrival));
        int time = 0;
        for (Process p : procs) {
            if (time < p.arrival) time = p.arrival;
            ganttBlocks.add(new GanttBlock(p.id, time, time + p.burst, p.color));
            time += p.burst;
            results.add(new Result(p.id, p.arrival, p.burst, time));
        }
    }

    /** 2. SJF — Shortest Job First (Non-Preemptive) */
    void sjf(List<Process> procs) {
        procs.sort(Comparator.comparingInt(x -> x.arrival));
        List<Process> ready = new ArrayList<>(), remaining = new ArrayList<>(procs);
        int time = 0;
        while (!remaining.isEmpty() || !ready.isEmpty()) {
            Iterator<Process> it = remaining.iterator();
            while (it.hasNext()) {
                Process p = it.next();
                if (p.arrival <= time) { ready.add(p); it.remove(); }
            }
            if (ready.isEmpty()) { time = remaining.get(0).arrival; continue; }
            ready.sort(Comparator.comparingInt(x -> x.burst));
            Process p = ready.remove(0);
            ganttBlocks.add(new GanttBlock(p.id, time, time + p.burst, p.color));
            time += p.burst;
            results.add(new Result(p.id, p.arrival, p.burst, time));
        }
    }

    /** 3. SJF Preemptive (Shortest Remaining Time First) */
    void sjfPreemptive(List<Process> procs) {
        List<Process> processes = new ArrayList<>();
        for (Process p : procs) {
            processes.add(p.copy());
        }
        
        int time = 0;
        int completed = 0;
        Process currentProcess = null;
        int currentStartTime = 0;
        
        while (completed < processes.size()) {
            Process shortestJob = null;
            int shortestRemaining = Integer.MAX_VALUE;
            
            for (Process p : processes) {
                if (p.arrival <= time && p.remaining > 0) {
                    if (p.remaining < shortestRemaining) {
                        shortestRemaining = p.remaining;
                        shortestJob = p;
                    }
                }
            }
            
            if (shortestJob == null) {
                time++;
                continue;
            }
            
            if (currentProcess != shortestJob) {
                if (currentProcess != null && currentStartTime < time) {
                    ganttBlocks.add(new GanttBlock(currentProcess.id, currentStartTime, time, currentProcess.color));
                }
                currentProcess = shortestJob;
                currentStartTime = time;
            }
            
            shortestJob.remaining--;
            time++;
            
            if (shortestJob.remaining == 0) {
                completed++;
                ganttBlocks.add(new GanttBlock(shortestJob.id, currentStartTime, time, shortestJob.color));
                results.add(new Result(shortestJob.id, shortestJob.arrival, shortestJob.burst, time));
                currentProcess = null;
            }
        }
    }

    /** 4. Round Robin */
    void roundRobin(List<Process> procs, int quantum) {
        procs.sort(Comparator.comparingInt(x -> x.arrival));
        Queue<Process> queue = new LinkedList<>();
        List<Process> remaining = new ArrayList<>(procs);
        int time = 0;
        Map<String, Integer> completionMap = new LinkedHashMap<>();

        while (!queue.isEmpty() || !remaining.isEmpty()) {
            Iterator<Process> it = remaining.iterator();
            while (it.hasNext()) {
                Process p = it.next();
                if (p.arrival <= time) { queue.add(p); it.remove(); }
            }
            if (queue.isEmpty()) {
                time = remaining.get(0).arrival; continue;
            }
            Process p = queue.poll();
            int exec = Math.min(quantum, p.remaining);
            ganttBlocks.add(new GanttBlock(p.id, time, time + exec, p.color));
            time += exec;
            p.remaining -= exec;

            it = remaining.iterator();
            while (it.hasNext()) {
                Process np = it.next();
                if (np.arrival <= time) { queue.add(np); it.remove(); }
            }

            if (p.remaining > 0) {
                queue.add(p);
            } else {
                completionMap.put(p.id, time);
            }
        }

        for (Process p : procs) {
            results.add(new Result(p.id, p.arrival, p.burst, completionMap.get(p.id)));
        }
    }

    /** 5. Priority Scheduling (Non-Preemptive) */
    void priorityScheduling(List<Process> procs) {
        procs.sort(Comparator.comparingInt(x -> x.arrival));
        List<Process> ready = new ArrayList<>(), remaining = new ArrayList<>(procs);
        int time = 0;
        while (!remaining.isEmpty() || !ready.isEmpty()) {
            Iterator<Process> it = remaining.iterator();
            while (it.hasNext()) {
                Process p = it.next();
                if (p.arrival <= time) { ready.add(p); it.remove(); }
            }
            if (ready.isEmpty()) { time = remaining.get(0).arrival; continue; }
            ready.sort(Comparator.comparingInt(x -> x.priority));
            Process p = ready.remove(0);
            ganttBlocks.add(new GanttBlock(p.id, time, time + p.burst, p.color));
            time += p.burst;
            results.add(new Result(p.id, p.arrival, p.burst, time));
        }
    }

    /** 6. Priority Preemptive */
    void priorityPreemptive(List<Process> procs) {
        List<Process> processes = new ArrayList<>();
        for (Process p : procs) {
            processes.add(p.copy());
        }
        
        int time = 0;
        int completed = 0;
        Process currentProcess = null;
        int currentStartTime = 0;
        
        while (completed < processes.size()) {
            Process highestPriority = null;
            int highestPriorityValue = Integer.MAX_VALUE;
            
            for (Process p : processes) {
                if (p.arrival <= time && p.remaining > 0) {
                    if (p.priority < highestPriorityValue) {
                        highestPriorityValue = p.priority;
                        highestPriority = p;
                    }
                }
            }
            
            if (highestPriority == null) {
                time++;
                continue;
            }
            
            if (currentProcess != highestPriority) {
                if (currentProcess != null && currentStartTime < time) {
                    ganttBlocks.add(new GanttBlock(currentProcess.id, currentStartTime, time, currentProcess.color));
                }
                currentProcess = highestPriority;
                currentStartTime = time;
            }
            
            highestPriority.remaining--;
            time++;
            
            if (highestPriority.remaining == 0) {
                completed++;
                ganttBlocks.add(new GanttBlock(highestPriority.id, currentStartTime, time, highestPriority.color));
                results.add(new Result(highestPriority.id, highestPriority.arrival, highestPriority.burst, time));
                currentProcess = null;
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    void runSimulation() {
        if (processes.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Add at least one process.", "Empty", JOptionPane.WARNING_MESSAGE);
            return;
        }
        
        // Commit any in-progress edits
        if (processTable.isEditing()) processTable.getCellEditor().stopCellEditing();

        // Sync table → processes
        if (!syncTableToProcesses()) return;

        // Clear previous results
        clearResults();

        List<Process> procs = new ArrayList<>();
        for (Process p : processes) procs.add(p.copy());

        int algo = algoBox.getSelectedIndex();
        switch (algo) {
            case 0 -> fcfs(procs);
            case 1 -> sjf(procs);
            case 2 -> sjfPreemptive(procs);
            case 3 -> roundRobin(procs, (int) quantumSpinner.getValue());
            case 4 -> priorityScheduling(procs);
            case 5 -> priorityPreemptive(procs);
        }

        // Update result table
        updateResultTable();

        // Averages
        updateAverages();

        ganttPanel.setBlocks(ganttBlocks);
        ganttPanel.repaint();
    }
    
    void clearResults() {
        ganttBlocks.clear();
        results.clear();
        resultModel.setRowCount(0);
        avgWaitLabel.setText("Avg Waiting: —");
        avgTurnLabel.setText("Avg Turnaround: —");
        avgWaitLabel.setForeground(MUTED);
        avgTurnLabel.setForeground(MUTED);
        ganttPanel.setBlocks(new ArrayList<>());
        ganttPanel.repaint();
    }
    
    void updateResultTable() {
        resultModel.setRowCount(0);
        for (Result r : results) {
            resultModel.addRow(new Object[]{r.pid, r.arrival, r.burst, r.completion, r.turnaround, r.waiting});
        }
        
        resultTable.setDefaultRenderer(Object.class, new PidColorRenderer());
    }
    
    void updateAverages() {
        if (results.isEmpty()) return;
        double avgWait = results.stream().mapToInt(r -> r.waiting).average().orElse(0);
        double avgTurn = results.stream().mapToInt(r -> r.turnaround).average().orElse(0);
        avgWaitLabel.setText(String.format("Avg Waiting: %.2f ms", avgWait));
        avgTurnLabel.setText(String.format("Avg Turnaround: %.2f ms", avgTurn));
        avgWaitLabel.setForeground(YELLOW);
        avgTurnLabel.setForeground(PURPLE);
    }
    
    void exportToCSV() {
        if (results.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No results to export. Run a simulation first.", "Export Error", JOptionPane.WARNING_MESSAGE);
            return;
        }
        
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("Save CSV File");
        fileChooser.setSelectedFile(new File("scheduling_results.csv"));
        
        if (fileChooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            if (!file.getName().toLowerCase().endsWith(".csv")) {
                file = new File(file.getAbsolutePath() + ".csv");
            }
            
            try (PrintWriter writer = new PrintWriter(file)) {
                // Write header
                writer.println("PID,Arrival,Burst,Completion,Turnaround,Waiting");
                
                // Write results
                for (Result r : results) {
                    writer.printf("%s,%d,%d,%d,%d,%d%n",
                        r.pid, r.arrival, r.burst, r.completion, r.turnaround, r.waiting);
                }
                
                // Write averages
                double avgWait = results.stream().mapToInt(r -> r.waiting).average().orElse(0);
                double avgTurn = results.stream().mapToInt(r -> r.turnaround).average().orElse(0);
                writer.println();
                writer.printf("Average Waiting Time,%.2f%n", avgWait);
                writer.printf("Average Turnaround Time,%.2f%n", avgTurn);
                
                JOptionPane.showMessageDialog(this, "Successfully exported to:\n" + file.getAbsolutePath(), 
                    "Export Complete", JOptionPane.INFORMATION_MESSAGE);
            } catch (IOException e) {
                JOptionPane.showMessageDialog(this, "Error exporting to CSV: " + e.getMessage(), 
                    "Export Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    boolean syncTableToProcesses() {
        boolean hasErrors = false;
        StringBuilder errors = new StringBuilder("Invalid inputs:\n");
        
        for (int i = 0; i < processes.size() && i < tableModel.getRowCount(); i++) {
            try {
                String arrivalStr = tableModel.getValueAt(i, 1).toString().trim();
                String burstStr = tableModel.getValueAt(i, 2).toString().trim();
                String priorityStr = tableModel.getValueAt(i, 3).toString().trim();
                
                if (arrivalStr.isEmpty() || burstStr.isEmpty() || priorityStr.isEmpty()) {
                    errors.append(processes.get(i).id).append(": All fields must be filled\n");
                    hasErrors = true;
                    continue;
                }
                
                int arrival = Integer.parseInt(arrivalStr);
                int burst = Integer.parseInt(burstStr);
                int priority = Integer.parseInt(priorityStr);
                
                if (arrival < 0) {
                    errors.append(processes.get(i).id).append(": Arrival time must be >= 0\n");
                    hasErrors = true;
                } else if (burst <= 0) {
                    errors.append(processes.get(i).id).append(": Burst time must be > 0\n");
                    hasErrors = true;
                } else if (priority < 0) {
                    errors.append(processes.get(i).id).append(": Priority must be >= 0\n");
                    hasErrors = true;
                } else {
                    processes.get(i).arrival = arrival;
                    processes.get(i).burst = burst;
                    processes.get(i).priority = priority;
                    processes.get(i).remaining = burst;
                }
            } catch (NumberFormatException e) {
                errors.append(processes.get(i).id).append(": Non-numeric value\n");
                hasErrors = true;
            }
        }
        
        if (hasErrors) {
            JOptionPane.showMessageDialog(this, errors.toString(), "Input Errors", JOptionPane.ERROR_MESSAGE);
            return false;
        }
        return true;
    }

    void addProcess() {
        Color c = PROC_COLORS[colorIndex % PROC_COLORS.length];
        String pid = "P" + (processes.size() + 1);
        Process p = new Process(pid, 0, 0, 0, c);
        processes.add(p);
        tableModel.addRow(new Object[]{pid, "", "", ""});
        colorIndex++;
    }

    void removeProcess() {
        int row = processTable.getSelectedRow();
        if (row >= 0 && row < processes.size()) {
            processes.remove(row);
            tableModel.removeRow(row);
            // Renumber remaining processes
            for (int i = row; i < processes.size(); i++) {
                String newPid = "P" + (i + 1);
                processes.get(i).id = newPid;
                tableModel.setValueAt(newPid, i, 0);
            }
        } else if (processes.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No processes to remove.", "Info", JOptionPane.INFORMATION_MESSAGE);
        } else {
            JOptionPane.showMessageDialog(this, "Please select a row to remove.", "Info", JOptionPane.INFORMATION_MESSAGE);
        }
    }
    
    void clearAllProcesses() {
        int confirm = JOptionPane.showConfirmDialog(this, 
            "Clear all processes? This action cannot be undone.", 
            "Confirm Clear", 
            JOptionPane.YES_NO_OPTION);
        
        if (confirm == JOptionPane.YES_OPTION) {
            processes.clear();
            tableModel.setRowCount(0);
            colorIndex = 0;
            clearResults();
        }
    }

    void addDefaultProcesses() {
        int[][] data = {{0,5,3},{1,3,1},{2,8,4},{3,2,2},{4,4,2}};
        for (int[] d : data) {
            Color c = PROC_COLORS[colorIndex % PROC_COLORS.length];
            String pid = "P" + (processes.size() + 1);
            processes.add(new Process(pid, d[0], d[1], d[2], c));
            tableModel.addRow(new Object[]{pid, d[0], d[1], d[2]});
            colorIndex++;
        }
    }

    // ─── Gantt Chart Component ────────────────────────────────────────────────
    class GanttPanel extends JPanel {
        List<GanttBlock> blocks = new ArrayList<>();
        void setBlocks(List<GanttBlock> b) { this.blocks = new ArrayList<>(b); }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(BG);
            g2.fillRect(0, 0, getWidth(), getHeight());

            if (blocks.isEmpty()) {
                g2.setColor(MUTED);
                g2.setFont(new Font("Monospaced", Font.PLAIN, 13));
                g2.drawString("Run a simulation to see the Gantt chart", 20, getHeight() / 2);
                return;
            }

            int totalTime = blocks.stream().mapToInt(b -> b.end).max().orElse(1);
            int margin = 8, barH = 36, top = 20;
            int w = getWidth() - margin * 2;
            double scale = (double) w / totalTime;

            // Merge consecutive same-pid blocks for display clarity
            List<GanttBlock> merged = new ArrayList<>();
            for (GanttBlock b : blocks) {
                if (!merged.isEmpty()) {
                    GanttBlock last = merged.get(merged.size() - 1);
                    if (last.pid.equals(b.pid) && last.end == b.start) {
                        merged.set(merged.size() - 1, new GanttBlock(b.pid, last.start, b.end, b.color));
                        continue;
                    }
                }
                merged.add(b);
            }

            for (GanttBlock b : merged) {
                int x  = margin + (int)(b.start * scale);
                int bw = Math.max(2, (int)((b.end - b.start) * scale) - 2);

                // Block fill
                Color fill = b.color;
                GradientPaint gp = new GradientPaint(x, top, fill.brighter(), x, top + barH, fill.darker());
                g2.setPaint(gp);
                g2.fillRoundRect(x, top, bw, barH, 8, 8);

                // Border
                g2.setColor(fill.brighter());
                g2.setStroke(new BasicStroke(1f));
                g2.drawRoundRect(x, top, bw, barH, 8, 8);

                // Label
                if (bw > 18) {
                    g2.setColor(Color.WHITE);
                    g2.setFont(new Font("Monospaced", Font.BOLD, 11));
                    FontMetrics fm = g2.getFontMetrics();
                    int lx = x + bw / 2 - fm.stringWidth(b.pid) / 2;
                    g2.drawString(b.pid, lx, top + barH / 2 + 4);
                }

                // Time ticks
                g2.setColor(MUTED);
                g2.setFont(new Font("Monospaced", Font.PLAIN, 9));
                g2.drawString(String.valueOf(b.start), x, top + barH + 14);
            }

            // Last tick
            if (!blocks.isEmpty()) {
                GanttBlock last = blocks.get(blocks.size() - 1);
                int lx = margin + (int)(last.end * scale);
                g2.setColor(MUTED);
                g2.setFont(new Font("Monospaced", Font.PLAIN, 9));
                g2.drawString(String.valueOf(last.end), lx, top + barH + 14);
            }
        }
    }

    // ─── Colour rows in result table by PID ──────────────────────────────────
    class PidColorRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v,
                boolean sel, boolean foc, int row, int col) {
            super.getTableCellRendererComponent(t, v, sel, foc, row, col);
            setBackground(SURFACE);
            setForeground(TEXT);
            setBorder(new EmptyBorder(4, 8, 4, 8));
            if (row < results.size()) {
                String pid = results.get(row).pid;
                for (Process p : processes) {
                    if (p.id.equals(pid) && col == 0) {
                        setForeground(p.color);
                        break;
                    }
                }
            }
            if (sel) setBackground(BORDER);
            return this;
        }
    }

    // ─── UI Helpers ──────────────────────────────────────────────────────────
    static JLabel label(String text, Color c, int size) {
        JLabel l = new JLabel(text);
        l.setForeground(c);
        l.setFont(new Font("Monospaced", Font.PLAIN, size));
        return l;
    }

    static JButton button(String text, Color fg, Color bg) {
        JButton b = new JButton(text);
        b.setFont(new Font("Monospaced", Font.BOLD, 12));
        b.setForeground(fg);
        b.setBackground(SURFACE);
        b.setBorder(new CompoundBorder(
            new LineBorder(fg, 1, true),
            new EmptyBorder(5, 14, 5, 14)
        ));
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addMouseListener(new MouseAdapter() {
            public void mouseEntered(MouseEvent e) { b.setBackground(fg); b.setForeground(bg); }
            public void mouseExited(MouseEvent e)  { b.setBackground(SURFACE); b.setForeground(fg); }
        });
        return b;
    }

    static void styleCombo(JComboBox<String> cb) {
        cb.setBackground(SURFACE);
        cb.setForeground(TEXT);
        cb.setFont(new Font("Monospaced", Font.PLAIN, 12));
        cb.setBorder(new CompoundBorder(new LineBorder(ACCENT, 1, true), new EmptyBorder(2, 4, 2, 4)));
        cb.setFocusable(false);
        cb.setOpaque(true);
        cb.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                label.setOpaque(true);
                label.setBackground(isSelected ? BORDER : SURFACE);
                label.setForeground(TEXT);
                label.setBorder(new EmptyBorder(4, 8, 4, 8));
                return label;
            }
        });
    }

    static void styleSpinner(JSpinner sp) {
        sp.setBackground(SURFACE);
        sp.setForeground(TEXT);
        sp.setFont(new Font("Monospaced", Font.PLAIN, 12));
        sp.setPreferredSize(new Dimension(60, 28));
        JComponent editor = sp.getEditor();
        if (editor instanceof JSpinner.DefaultEditor de) {
            de.getTextField().setBackground(SURFACE);
            de.getTextField().setForeground(TEXT);
            de.getTextField().setCaretColor(ACCENT);
            de.getTextField().setFont(new Font("Monospaced", Font.PLAIN, 12));
        }
    }

    static JTable styledTable(DefaultTableModel model) {
        JTable t = new JTable(model);
        t.setBackground(SURFACE);
        t.setForeground(TEXT);
        t.setFont(new Font("Monospaced", Font.PLAIN, 12));
        t.setRowHeight(28);
        t.setGridColor(BORDER);
        t.setSelectionBackground(BORDER);
        t.setSelectionForeground(TEXT);
        t.setShowHorizontalLines(true);
        t.setShowVerticalLines(false);
        t.setFillsViewportHeight(true);

        JTableHeader hdr = t.getTableHeader();
        hdr.setBackground(BG);
        hdr.setForeground(MUTED);
        hdr.setFont(new Font("Monospaced", Font.BOLD, 12));
        hdr.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));
        hdr.setReorderingAllowed(false);

        // Cell renderer
        t.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            public Component getTableCellRendererComponent(JTable tbl, Object v,
                    boolean sel, boolean foc, int r, int c) {
                super.getTableCellRendererComponent(tbl, v, sel, foc, r, c);
                setBackground(sel ? BORDER : (r % 2 == 0 ? SURFACE : BG));
                setForeground(TEXT);
                setBorder(new EmptyBorder(4, 8, 4, 8));
                return this;
            }
        });
        return t;
    }

    static JScrollPane darkScroll(Component c) {
        JScrollPane sp = new JScrollPane(c);
        sp.getViewport().setBackground(SURFACE);
        sp.setBorder(new LineBorder(BORDER));
        sp.setBackground(SURFACE);
        return sp;
    }

    static JPanel card(String title) {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(SURFACE);
        p.setBorder(new CompoundBorder(
            new MatteBorder(1, 0, 0, 0, BORDER),
            new EmptyBorder(12, 16, 12, 16)
        ));
        JLabel lbl = new JLabel(title);
        lbl.setForeground(MUTED);
        lbl.setFont(new Font("Monospaced", Font.BOLD, 12));
        lbl.setBorder(new EmptyBorder(0, 0, 6, 0));
        p.add(lbl, BorderLayout.NORTH);
        return p;
    }

    // ─── Main ────────────────────────────────────────────────────────────────
    public static void main(String[] args) {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
        catch (Exception ignored) {}
        UIManager.put("ScrollBar.background", BG);
        UIManager.put("ScrollBar.thumb", BORDER);
        UIManager.put("ScrollBar.thumbHighlight", MUTED);
        UIManager.put("ScrollBar.track", SURFACE);
        SwingUtilities.invokeLater(CPUSchedulingSimulator::new);
    }
}