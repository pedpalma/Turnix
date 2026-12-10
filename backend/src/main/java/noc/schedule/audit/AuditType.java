package noc.schedule.audit;

/** O que a auditoria guarda. O texto de cada um fica no site. */
public enum AuditType {

	LOGIN_SUCCEEDED,

	/** Usuário ou senha errados. Guarda o usuário digitado, mesmo que a conta não exista. */
	LOGIN_FAILED,

	/** O erro que atingiu o limite de tentativas: o login fica bloqueado por um tempo. */
	LOGIN_BLOCKED,

	LOGOUT,

	PASSWORD_CHANGED,

	/** O erro de senha atual, na troca ou em uma confirmação, que atingiu o limite de tentativas. */
	PASSWORD_BLOCKED,

	BACKUP_DOWNLOADED,

	/** Arquivo conferido; o detalhe diz se ele passou na verificação. */
	BACKUP_VERIFIED,

	BACKUP_RESTORED,

	/** Restauração recusada; o detalhe traz o código do erro. */
	BACKUP_RESTORE_FAILED,

	CALENDAR_LINK_CREATED,

	CALENDAR_LINK_REPLACED,

	/** O detalhe traz o mês. */
	SPREADSHEET_EXPORTED,

	/** Pedido recusado por falta de permissão; o detalhe traz o método e o caminho. */
	ACCESS_DENIED

}
