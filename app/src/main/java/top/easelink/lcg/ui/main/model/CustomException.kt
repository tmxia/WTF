package top.easelink.lcg.ui.main.model

import top.easelink.lcg.network.NetworkException as NetException






class BlockException(override val alertMessage: String) : NetException.Blocked(alertMessage)

class NetworkException() : NetException.IoError("网络异常", null)

class LoginRequiredException : NetException.LoginRequired()

class AntiScrapingException : NetException.AntiScraping()
