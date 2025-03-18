import React from 'react';
import './../main.scss';

import Main from './Main';
import { ThemeProvider, createTheme } from '@mui/material/styles';
import CssBaseline from '@mui/material/CssBaseline';
import { useAppSelector } from './hooks';
import { SnackbarProvider } from './components/SnackbarProvider';
import { refreshSession } from './api/AuthInterceptor';

function App() {
    const theme = useAppSelector(state => state.theme.theme);

    React.useEffect(() => {
        // Rehydrate the in-memory access token from the HttpOnly refresh cookie.
        refreshSession();
    }, []);

    const lightTheme = createTheme({
        palette: {
            mode: 'light',
            primary: {
                main: '#1D4ED8',
                light: '#3B82F6',
                dark: '#1E40AF',
            },
            secondary: {
                main: '#475467',
                light: '#667085',
                dark: '#344054',
            },
            background: {
                default: '#F7F8FA',
                paper: '#ffffff',
            },
        },
        typography: {
            fontFamily: '"Roboto", "Helvetica", "Arial", sans-serif',
            h5: {
                fontWeight: 600,
            },
        },
        shape: {
            borderRadius: 8,
        },
        components: {
            MuiCard: {
                styleOverrides: {
                    root: {
                        borderRadius: 12,
                        border: '1px solid #E4E7EC',
                        boxShadow: '0 1px 2px rgba(16, 24, 40, 0.04)',
                    },
                },
            },
            MuiButton: {
                styleOverrides: {
                    root: {
                        borderRadius: 8,
                        textTransform: 'none',
                        fontWeight: 600,
                    },
                },
            },
        },
    });

    const darkTheme = createTheme({
        palette: {
            mode: 'dark',
            primary: {
                main: '#93C5FD',
                light: '#BFDBFE',
                dark: '#60A5FA',
            },
            secondary: {
                main: '#94A3B8',
                light: '#CBD5E1',
                dark: '#64748B',
            },
            background: {
                default: '#121212',
                paper: '#1e1e1e',
            },
        },
        typography: {
            fontFamily: '"Roboto", "Helvetica", "Arial", sans-serif',
            h5: {
                fontWeight: 600,
            },
        },
        shape: {
            borderRadius: 8,
        },
        components: {
            MuiCard: {
                styleOverrides: {
                    root: {
                        borderRadius: 12,
                        border: '1px solid rgba(255,255,255,0.12)',
                        boxShadow: 'none',
                    },
                },
            },
            MuiButton: {
                styleOverrides: {
                    root: {
                        borderRadius: 8,
                        textTransform: 'none',
                        fontWeight: 600,
                    },
                },
            },
        },
    });

    return (
        <ThemeProvider theme={theme ? lightTheme : darkTheme}>
            <CssBaseline />
            <SnackbarProvider>
                <Main />
            </SnackbarProvider>
        </ThemeProvider>
    );
}

export default App;
