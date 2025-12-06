package org.example;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Scanner;

public class client {

    // 🌟 [Configuration] Server Address (ngrok or local IP)
    private static final String MIDDLE_SERVER_HOST = "0.tcp.jp.ngrok.io";
    private static final int MIDDLE_SERVER_PORT = 18467;
    private static Socket cliSocket = null;
    private static BufferedReader br = null;
    private static BufferedWriter bw = null;

    private static boolean isLoggedIn = false;
    private static String authToken = null;
    private static String userRole = null;

    // 🌟 Menu State Machine
    // 0: Main Menu
    // 1: Simple Menu Lookup (Select Cafeteria)
    // 2: Order - Select Cafeteria Phase
    // 3: Order - Select Menu Item (ID, Quantity) Phase
    private static int menuState = 0;

    public static void main(String args[]) {
        // Set console encoding to UTF-8
        try {
            System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
            System.setErr(new PrintStream(System.err, true, StandardCharsets.UTF_8));
        } catch (Exception e) {
            // Ignore if setting fails
        }

        Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8);
        connectToServer();

        while (true) {
            try {
                if (cliSocket == null || cliSocket.isClosed()) {
                    System.out.println("🔄 Attempting to reconnect to server...");
                    Thread.sleep(3000);
                    if (!connectToServer()) continue;
                }

                printPrompt();

                String userInput;
                if (scanner.hasNextLine()) {
                    userInput = scanner.nextLine();
                } else {
                    break;
                }

                if (userInput.trim().isEmpty()) continue;

                if (userInput.equalsIgnoreCase("quit")) {
                    System.out.println("👋 Exiting...");
                    break;
                }

                String messageToSend = convertToProtocol(userInput, scanner);

                // Do not send if null (internal state change, etc.)
                if (messageToSend == null) continue;

                if (bw != null) {
                    bw.write(messageToSend + "\r\n");
                    bw.flush();
                } else {
                    throw new SocketException("Connection lost");
                }

                handleServerResponse(br, userInput);

            } catch (SocketException e) {
                System.err.println("\n❌ Server connection lost.");
                cleanup();
            } catch (IOException e) {
                System.err.println("\n⚠️ Communication error: " + e.getMessage());
                cleanup();
            } catch (InterruptedException e) {
                break;
            }
        }
        cleanup();
        scanner.close();
    }

    private static boolean connectToServer() {
        try {
            cleanup();
            System.out.print("⏳ Connecting to server(" + MIDDLE_SERVER_HOST + ")... ");
            cliSocket = new Socket();
            cliSocket.connect(new InetSocketAddress(MIDDLE_SERVER_HOST, MIDDLE_SERVER_PORT), 3000);
            cliSocket.setSoTimeout(10000);
            br = new BufferedReader(new InputStreamReader(cliSocket.getInputStream(), StandardCharsets.UTF_8));
            bw = new BufferedWriter(new OutputStreamWriter(cliSocket.getOutputStream(), StandardCharsets.UTF_8));
            System.out.println("✅ Success!");
            return true;
        } catch (IOException e) {
            System.out.println("❌ Failed");
            return false;
        }
    }

    private static void cleanup() {
        try {
            if (bw != null) bw.close();
            if (br != null) br.close();
            if (cliSocket != null && !cliSocket.isClosed()) cliSocket.close();
        } catch (IOException e) { }
        cliSocket = null;
        bw = null;
        br = null;
        isLoggedIn = false;
        authToken = null;
        userRole = null;
        menuState = 0;
    }

    // 🌟 [UI] Print prompt based on current state
    private static void printPrompt() {
        System.out.println();
        if (cliSocket == null || cliSocket.isClosed()) {
            System.out.print("🚫 [No Connection] > ");
        } else if (!isLoggedIn) {
            System.out.print("🔒 [Login] Input (e.g., LOGIN ID:test PWD:1234) > ");
        } else {
            switch (menuState) {
                case 0: // Main Menu
                    System.out.printf("👤 [%s] Select Menu > ", userRole);
                    break;
                case 1: // Menu Lookup (Select Cafeteria)
                    System.out.print("📖 [Select Cafeteria] (1.Student 2.Faculty 3.Snack 0.Cancel) > ");
                    break;
                case 2: // Order (Select Cafeteria)
                    System.out.print("🛒 [Select Cafeteria for Order] (1.Student 2.Faculty 3.Snack 0.Cancel) > ");
                    break;
                case 3: // Order (Input ID)
                    // Menu list is already displayed
                    System.out.print("📝 [Enter Order] Enter 'ID' and 'Quantity' from above (e.g., 101 2) > ");
                    break;
            }
        }
    }

    // 🌟 [Logic] Convert user input to server protocol
    private static String convertToProtocol(String input, Scanner scanner) {
        String trimmed = input.trim();

        if (!isLoggedIn) return trimmed;

        // --- 0. Main Menu ---
        if (menuState == 0) {
            if (trimmed.equals("1")) {
                menuState = 1; // Lookup Mode
                return null;   // Return null to refresh prompt
            }
            if (trimmed.equals("2")) {
                menuState = 2; // Order Mode (Select Cafeteria Phase)
                return null;
            }
            if (trimmed.equals("3")) { // Check Payment
                System.out.print("   ↳ 💳 Enter Order ID to check: ");
                String ordId = scanner.nextLine();
                return String.format("PAYMENT_SELECT TOKEN:%s ORDER:%s", authToken, ordId);
            }
        }

        // --- 1. Simple Lookup (Select Cafeteria) ---
        else if (menuState == 1) {
            menuState = 0; // Return to main after lookup
            return createMenuListRequest(trimmed);
        }

        // --- 2. Start Order (Select Cafeteria -> Show Menu) ---
        else if (menuState == 2) {
            String request = createMenuListRequest(trimmed);
            if (request != null) {
                // If cafeteria selected correctly, request menu list from server
                // Change state to '3 (Select Menu Item)' and wait for next input
                menuState = 3;
                return request;
            } else {
                menuState = 0; // Cancel/Error returns to main
                return null;
            }
        }

        // --- 3. Input Order (Enter ID from menu list) ---
        else if (menuState == 3) {
            menuState = 0; // Return to main after order

            // Parse input (e.g., "101 2")
            String[] parts = trimmed.split("\\s+");
            if (parts.length < 2) {
                System.out.println("⚠️ Invalid format. (e.g., 101 2)");
                return null;
            }
            String scheduleId = parts[0];
            String quantity = parts[1];

            // Send order creation request
            return String.format("ORDER_CREATE TOKEN:%s SCHEDULE:%s QTY:%s", authToken, scheduleId, quantity);
        }

        return trimmed;
    }

    // Helper method to create MENU_LIST request string from input(1,2,3)
    private static String createMenuListRequest(String input) {
        String restaurant;
        switch (input) {
            case "1": restaurant = "STUDENT"; break;
            case "2": restaurant = "FACULTY"; break;
            case "3": restaurant = "SNACK"; break;
            case "0": System.out.println("Cancelled."); return null;
            default: System.out.println("Invalid input."); return null;
        }
        String today = LocalDate.now().toString();
        // Request all menus (including Lunch/Dinner)
        return String.format("MENU_LIST TOKEN:%s RESTAURANT:%s DATE:%s TIME:ALL",
                authToken, restaurant, today);
    }

    private static void handleServerResponse(BufferedReader br, String clientRequest) throws IOException {
        StringBuilder fullResponse = new StringBuilder();
        String line;
        boolean endTagReceived = false;

        try {
            while ((line = br.readLine()) != null) {
                if (line.equals("---END_OF_RESPONSE---")) {
                    endTagReceived = true;
                    break;
                }
                if (!line.startsWith("DB Response Start:")) {
                    fullResponse.append(line).append("\n");
                }

                if (line.contains("LOGIN_SUCCESS")) {
                    isLoggedIn = true;
                    if (line.contains("ROLE:")) {
                        String[] parts = line.split("ROLE:");
                        if (parts.length > 1) userRole = parts[1].trim().split("\\s+")[0];
                    }
                    if (line.contains("TOKEN:")) {
                        String[] parts = line.split("TOKEN:");
                        if (parts.length > 1) {
                            authToken = parts[1].trim().split("\\s+")[0];
                            System.out.println("🔑 Auth token saved.");
                        }
                    }
                }
            }
        } catch (SocketTimeoutException e) {
            System.out.println("⚠️ Response timeout.");
            return;
        }

        if (line == null && !endTagReceived) throw new SocketException("Server disconnected");

        String responseBody = fullResponse.toString().trim();

        if (responseBody.startsWith("Error:")) {
            System.out.println("❌ " + responseBody);
            // Reset state on error (if error occurs during order, return to main)
            if (menuState == 3) menuState = 0;
            return;
        }

        System.out.println(responseBody);
    }
}