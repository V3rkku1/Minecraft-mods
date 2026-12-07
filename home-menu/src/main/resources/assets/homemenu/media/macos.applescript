-- Prints the Spotify or Apple Music track as one tab-separated line, or nothing.
if application "Spotify" is running then
	try
		tell application "Spotify" to return "Spotify" & tab & (player state as text) & tab & (name of current track) & tab & (artist of current track) & tab & ((player position * 1000) as integer) & tab & (duration of current track) & tab & (artwork url of current track)
	end try
end if
if application "Music" is running then
	try
		tell application "Music" to return "Music" & tab & (player state as text) & tab & (name of current track) & tab & (artist of current track) & tab & ((player position * 1000) as integer) & tab & ((duration of current track) * 1000 as integer) & tab & ""
	end try
end if
return ""
