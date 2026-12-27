package org.aeoncorex.torkforge.logger;

import android.util.Log;



public class Logger {

    public final static String INPUT = "[I] ";
    public final static String OUTPUT = "[O] ";
    public final static String ERROR = "[E] ";

    private String lastTool = LogTool.SHELL;

    public Logger() {
    }

    public void writeLine(String line, int type) {
        if (line == null) return;
        String tool;
        if (type == 1) {
            tool = LogTool.classify(line);
            lastTool = tool;
            line = stripBreadcrumb(line);
        } else {
            tool = lastTool;
        }
        forward(line, type, tool);
    }

    public void writeLine(String line, int type, String tool) {
        if (line == null) return;
        if (tool == null || tool.isEmpty()) {
            writeLine(line, type);
            return;
        }
        lastTool = tool;
        if (type == 1) line = stripBreadcrumb(line);
        forward(line, type, tool);
    }

    private void forward(String line, int type, String tool) {
        LogStore store = LogStore.peek();
        if (store != null) {
            store.add(typeToLevel(type), tool, line);
        }
        Log.println(type == 3 ? Log.ERROR : Log.DEBUG, "LOGGER", line);
    }

    private static int typeToLevel(int type) {
        switch (type) {
            case 1: return LogEntry.CMD;
            case 2: return LogEntry.OUT;
            case 3: return LogEntry.ERR;
            default: return LogEntry.INFO;
        }
    }

    private static String stripBreadcrumb(String line) {
        String[] crumbs = {
                "Executing chroot command: ",
                "Executing command: ",
                "Command: ",
        };
        for (String c : crumbs) {
            if (line.startsWith(c)) return line.substring(c.length());
        }
        return line;
    }


}
